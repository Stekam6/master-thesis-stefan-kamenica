use async_trait::async_trait;
use eternaltwin_core::clock::{Clock, ClockRef};
use eternaltwin_core::core::{Handler, Instant, RawUserDot};
use eternaltwin_core::email::EmailAddress;
use eternaltwin_core::password::PasswordHash;
use eternaltwin_core::patch::SimplePatch;
use eternaltwin_core::temporal::Temporal;
use eternaltwin_core::types::WeakError;
use eternaltwin_core::user::store::create_user::{CreateUserError, CreateUserOptions};
use eternaltwin_core::user::store::delete_user::{DeleteUser, DeleteUserError};
use eternaltwin_core::user::store::enable_user::{EnableUser, EnableUserError, EnableUserSummary};
use eternaltwin_core::user::store::get_short_user::{GetShortUserError, GetShortUserOptions};
use eternaltwin_core::user::store::get_user::{GetUserError, GetUserOptions, GetUserResult};
use eternaltwin_core::user::store::get_user_tos::{GetUserTos, GetUserTosError, UserWithTos};
use eternaltwin_core::user::store::get_user_with_password::{
  GetUserWithPassword, GetUserWithPasswordError, UserWithPassword,
};
use eternaltwin_core::user::store::hard_delete_user::{HardDeleteUser, HardDeleteUserError};
use eternaltwin_core::user::store::update_user::{UpdateUserError, UpdateUserOptions, UpdateUserPatch};
use eternaltwin_core::user::store::update_user_tos::{UpdateUserTosError, UpdateUserTosOptions};
use eternaltwin_core::user::store::upsert_seed_user::{UpsertSeedUserError, UpsertSeedUserOptions};
use eternaltwin_core::user::{
  CompleteSimpleUser, ShortUser, SimpleUser, USER_DISPLAY_NAME_LOCK_DURATION, USER_PASSWORD_LOCK_DURATION,
  USERNAME_LOCK_DURATION, UserDisplayName, UserDisplayNameVersion, UserDisplayNameVersions, UserFields, UserId,
  UserIdRef, UserRef, Username, UsernameVersion, UsernameVersions,
};
use eternaltwin_core::uuid::{UuidGenerator, UuidGeneratorRef};
use std::collections::hash_map::Entry;
use std::collections::{HashMap, HashSet};
use std::sync::RwLock;

struct MemUserSnapshot<'a> {
  user: &'a MemUser,
  time: Option<Instant>,
}

impl From<MemUserSnapshot<'_>> for ShortUser {
  fn from(user: MemUserSnapshot<'_>) -> Self {
    let MemUserSnapshot { user, time } = user;
    Self {
      id: user.id,
      display_name: UserDisplayNameVersions {
        current: UserDisplayNameVersion {
          value: user.display_name.at(time).unwrap().into_value().clone(),
        },
      },
    }
  }
}

impl From<MemUserSnapshot<'_>> for SimpleUser {
  fn from(user: MemUserSnapshot<'_>) -> Self {
    let MemUserSnapshot { user, time } = user;
    Self {
      id: user.id,
      created_at: user.created_at,
      deleted_at: user.deleted.map(|d| d.time),
      display_name: UserDisplayNameVersions {
        current: UserDisplayNameVersion {
          value: user.display_name.at(time).unwrap().into_value().clone(),
        },
      },
      is_administrator: user.is_administrator,
    }
  }
}

impl From<MemUserSnapshot<'_>> for CompleteSimpleUser {
  fn from(user: MemUserSnapshot<'_>) -> Self {
    let MemUserSnapshot { user, time } = user;
    Self {
      id: user.id,
      display_name: UserDisplayNameVersions {
        current: UserDisplayNameVersion {
          value: user.display_name.at(time).unwrap().into_value().clone(),
        },
      },
      is_administrator: user.is_administrator,
      created_at: user.created_at,
      deleted_at: None,
      username: user.username.at(time).unwrap().into_value().clone(),
      email_address: user.email_address.at(time).unwrap().into_value().clone(),
      has_password: user.password.at(time).unwrap().into_value().is_some(),
    }
  }
}

#[derive(Debug)]
pub(crate) struct StoreState {
  users: HashMap<UserId, MemUser>,
  users_by_username: HashMap<Username, Temporal<Option<UserId>>>,
  users_by_email: HashMap<EmailAddress, Temporal<Option<UserId>>>,
}

impl StoreState {
  fn new() -> Self {
    Self {
      users: HashMap::new(),
      users_by_username: HashMap::new(),
      users_by_email: HashMap::new(),
    }
  }

  fn create(&mut self, time: Instant, user_id: UserId, cmd: CreateUserOptions) -> &MemUser {
    let mem_user = MemUser {
      id: user_id,
      created_at: time,
      deleted: None,
      display_name: Temporal::new(time, cmd.display_name.clone()),
      email_address: Temporal::new(time, cmd.email.clone()),
      username: Temporal::new(time, cmd.username.clone()),
      password: Temporal::new(time, cmd.password.clone()),
      is_administrator: self.users.is_empty(),
      is_tos_accepted: false,
      tos_acceptation_date: None,
    };
    let mem_user = match self.users.entry(mem_user.id) {
      Entry::Occupied(_) => panic!("UserIdConflict"),
      Entry::Vacant(e) => e.insert(mem_user),
    };
    if let Some(username) = &cmd.username {
      match self.users_by_username.entry(username.clone()) {
        Entry::Occupied(_) => panic!("UsernameConflict"),
        Entry::Vacant(e) => e.insert(Temporal::new(time, Some(mem_user.id))),
      };
    }
    if let Some(email) = &cmd.email {
      match self.users_by_email.entry(email.clone()) {
        Entry::Occupied(_) => panic!("EmailConflict"),
        Entry::Vacant(e) => e.insert(Temporal::new(time, Some(mem_user.id))),
      };
    }
    mem_user
  }

  fn upsert_seed(
    &mut self,
    time: Instant,
    fresh_id: UserId,
    cmd: UpsertSeedUserOptions,
  ) -> Result<&MemUser, UpsertSeedUserError> {
    let (user_id, is_new) = match self.get(&cmd.r#ref, Some(time)) {
      Some(old) => {
        // update existing user
        assert!(old.created_at <= time);
        (old.id, false)
      }
      None => {
        // insert new user
        let id = cmd.r#ref.as_id_ref().map(|r| r.id).unwrap_or(fresh_id);
        (id, true)
      }
    };
    if let Some(username) = cmd.username.as_ref() {
      let current = self
        .users_by_username
        .get(username)
        .and_then(|t| t.at(Some(time)).and_then(|s| **s.value()));
      if let Some(current) = current
        && current != user_id
      {
        return Err(UpsertSeedUserError::UsernameConflict(
          username.clone(),
          UserIdRef::new(current),
        ));
      }
    }
    if let Some(email) = cmd.email.as_ref() {
      let current = self
        .users_by_email
        .get(email)
        .and_then(|t| t.at(Some(time)).and_then(|s| **s.value()));
      if let Some(current) = current
        && current != user_id
      {
        return Err(UpsertSeedUserError::EmailConflict(
          email.clone(),
          UserIdRef::new(current),
        ));
      }
    }
    // At this point we checked there are no conflicts and the write will succeed
    if is_new {
      let mem_user = MemUser {
        id: user_id,
        created_at: time,
        deleted: None,
        display_name: Temporal::new(time, cmd.display_name.clone()),
        email_address: Temporal::new(time, cmd.email.clone()),
        username: Temporal::new(time, cmd.username.clone()),
        password: Temporal::new(time, cmd.password.clone()),
        is_administrator: cmd.is_administrator,
        is_tos_accepted: false,
        tos_acceptation_date: None,
      };
      let mem_user = match self.users.entry(user_id) {
        Entry::Occupied(_) => panic!("user id conflict is not possible at this point"),
        Entry::Vacant(e) => e.insert(mem_user),
      };
      if let Some(username) = &cmd.username {
        match self.users_by_username.entry(username.clone()) {
          Entry::Occupied(_) => panic!("username conflict is not possible at this point"),
          Entry::Vacant(e) => e.insert(Temporal::new(time, Some(user_id))),
        };
      }
      if let Some(email) = &cmd.email {
        match self.users_by_email.entry(email.clone()) {
          Entry::Occupied(_) => panic!("email address conflict is not possible at this point"),
          Entry::Vacant(e) => e.insert(Temporal::new(time, Some(user_id))),
        };
      }
      Ok(mem_user)
    } else {
      let mem_user = self.users.get_mut(&user_id).expect("user exists at this point");
      let cur_display_name = mem_user
        .display_name
        .at(Some(time))
        .map(|s| s.into_value())
        .expect("display name is defined at this time");
      if cur_display_name != &cmd.display_name {
        mem_user.display_name.set(time, cmd.display_name.clone());
      }
      let cur_email = mem_user
        .email_address
        .at(Some(time))
        .map(|s| s.into_value())
        .expect("email address is defined at this time");
      if cur_email != &cmd.email {
        if let Some(cur_email) = cur_email
          && let Some(old) = self.users_by_email.get_mut(cur_email)
        {
          old.set(time, None);
        }
        mem_user.email_address.set(time, cmd.email.clone());
        if let Some(new_email) = cmd.email.clone() {
          match self.users_by_email.entry(new_email) {
            Entry::Occupied(mut e) => e.get_mut().set(time, Some(user_id)),
            Entry::Vacant(e) => {
              e.insert(Temporal::new(time, Some(user_id)));
            }
          };
        }
      }
      let cur_username = mem_user
        .username
        .at(Some(time))
        .map(|s| s.into_value())
        .expect("username is defined at this time");
      if cur_username != &cmd.username {
        if let Some(cur_username) = cur_username
          && let Some(old) = self.users_by_username.get_mut(cur_username)
        {
          old.set(time, None);
        }
        mem_user.username.set(time, cmd.username.clone());
        if let Some(new_username) = cmd.username.clone() {
          match self.users_by_username.entry(new_username) {
            Entry::Occupied(mut e) => e.get_mut().set(time, Some(user_id)),
            Entry::Vacant(e) => {
              e.insert(Temporal::new(time, Some(user_id)));
            }
          };
        }
      }
      let cur_password = mem_user
        .password
        .at(Some(time))
        .map(|s| s.into_value())
        .expect("password is defined at this time");
      if cur_password != &cmd.password {
        mem_user.password.set(time, cmd.password.clone());
      }
      mem_user.is_administrator = cmd.is_administrator;
      Ok(mem_user)
    }
  }

  /// Converts a user reference at a point in time into an id
  ///
  /// - `None` if no user found
  /// - `Some(user_id, verified_to_exist)`
  fn ref_to_id(&self, user_ref: &UserRef, time: Option<Instant>) -> Option<(UserId, bool)> {
    Some(match user_ref {
      UserRef::Id(r) => (r.id, false),
      UserRef::Username(r) => {
        let uid = self
          .users_by_username
          .get(&r.username)? // Never used
          .at(time)? // time < firstUse
          .into_value();
        let uid = (*uid)?; // unused at `time`
        (uid, true)
      }
      UserRef::Email(r) => {
        let uid = self
          .users_by_email
          .get(&r.email)? // Never used
          .at(time)? // time < firstUse
          .into_value();
        let uid = (*uid)?; // unused at `time`
        (uid, true)
      }
    })
  }

  fn get(&self, user_ref: &UserRef, time: Option<Instant>) -> Option<&MemUser> {
    let (uid, verified_to_exist) = self.ref_to_id(user_ref, time)?;
    let user = self.users.get(&uid);
    if verified_to_exist {
      debug_assert!(user.is_some())
    }
    user
  }

  fn update(&mut self, cmd: UpdateUserOptions) -> Result<&MemUser, UpdateUserError> {
    let user = self.users.get_mut(&cmd.r#ref.id);
    let user = match user {
      Some(u) => u,
      None => return Err(UpdateUserError::NotFound(cmd.r#ref)),
    };
    if cmd.patch.display_name.is_set() {
      let lock_period = user.display_name.time()..(user.display_name.time() + USER_DISPLAY_NAME_LOCK_DURATION);
      // Do not lock on creation
      if lock_period.start != user.created_at && lock_period.contains(&cmd.now) {
        return Err(UpdateUserError::LockedDisplayName(
          cmd.r#ref,
          lock_period.into(),
          cmd.now,
        ));
      }
    }
    if cmd.patch.username.is_set() {
      let lock_period = user.username.time()..(user.username.time() + USERNAME_LOCK_DURATION);
      if user.username.current_value().is_some() && lock_period.contains(&cmd.now) {
        return Err(UpdateUserError::LockedUsername(cmd.r#ref, lock_period.into(), cmd.now));
      }
    }
    if cmd.patch.password.is_set() {
      let lock_period = user.password.time()..(user.password.time() + USER_PASSWORD_LOCK_DURATION);
      if user.password.current_value().is_some() && lock_period.contains(&cmd.now) {
        return Err(UpdateUserError::LockedPassword(cmd.r#ref, lock_period.into(), cmd.now));
      }
    }
    if let SimplePatch::Set(display_name) = &cmd.patch.display_name {
      user.display_name.set(cmd.now, display_name.clone());
    }
    if let SimplePatch::Set(username) = &cmd.patch.username {
      user.username.set(cmd.now, username.clone());
    }
    if let SimplePatch::Set(password) = &cmd.patch.password {
      user.password.set(cmd.now, password.clone());
    }
    Ok(user)
  }

  fn delete(&mut self, cmd: DeleteUser) -> Result<&MemUser, DeleteUserError> {
    let now = cmd.now;
    let user_ref = cmd.user;
    let user = self.users.get_mut(&user_ref.id);
    let user = match user {
      Some(u) => u,
      None => return Err(DeleteUserError::NotFound(cmd.user)),
    };
    if user.deleted.is_some() {
      return Err(DeleteUserError::Gone(cmd.user));
    }
    user.deleted = Some(RawUserDot {
      time: now,
      user: cmd.actor,
    });
    Ok(user)
  }

  fn hard_delete(&mut self, cmd: HardDeleteUser) -> Result<MemUser, HardDeleteUserError> {
    let user_ref = cmd.user;
    let user = self.users.remove(&user_ref.id);
    let user = match user {
      Some(u) => u,
      None => return Err(HardDeleteUserError::NotFound(user_ref)),
    };
    let mut usernames: HashSet<&Username> = HashSet::new();
    for snapshot in user.username.iter() {
      if let Some(username) = snapshot.value() {
        usernames.insert(username);
      }
    }
    for username in usernames {
      let history = self.users_by_username.get_mut(username).unwrap();
      *history = history.map(|snapshot| snapshot.value().filter(|uid| *uid != user.id));
    }
    Ok(user)
  }
}

#[derive(Debug)]
pub(crate) struct MemUser {
  id: UserId,
  created_at: Instant,
  deleted: Option<RawUserDot>,
  display_name: Temporal<UserDisplayName>,
  email_address: Temporal<Option<EmailAddress>>,
  username: Temporal<Option<Username>>,
  password: Temporal<Option<PasswordHash>>,
  is_administrator: bool,
  is_tos_accepted: bool,
  tos_acceptation_date: Option<Instant>,
}

impl MemUser {
  fn at(&self, time: Option<Instant>) -> MemUserSnapshot<'_> {
    if let Some(time) = time {
      assert!(self.created_at <= time);
    }
    MemUserSnapshot { user: self, time }
  }
}

pub struct MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  pub(crate) clock: TyClock,
  pub(crate) uuid_generator: TyUuidGenerator,
  pub(crate) state: RwLock<StoreState>,
}

impl<TyClock, TyUuidGenerator> MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  pub fn new(clock: TyClock, uuid_generator: TyUuidGenerator) -> Self {
    Self {
      clock,
      uuid_generator,
      state: RwLock::new(StoreState::new()),
    }
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<EnableUser> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, _cmd: EnableUser) -> Result<EnableUserSummary, EnableUserError> {
    Err(EnableUserError::Other(WeakError::new(
      "not implemented: MemUserStore::enabled_user",
    )))
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<CreateUserOptions> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, command: CreateUserOptions) -> Result<CompleteSimpleUser, CreateUserError> {
    let user_id = UserId::from(self.uuid_generator.uuid_generator().next());
    let time = self.clock.clock().now();
    let mut state = self.state.write().unwrap();
    let mem_user = state.create(time, user_id, command);
    let user: CompleteSimpleUser = mem_user.at(Some(time)).into();
    Ok(user)
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<UpsertSeedUserOptions> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, command: UpsertSeedUserOptions) -> Result<CompleteSimpleUser, UpsertSeedUserError> {
    let fresh_id = UserId::from(self.uuid_generator.uuid_generator().next());
    let time = self.clock.clock().now();
    let mut state = self.state.write().unwrap();
    let mem_user = state.upsert_seed(time, fresh_id, command)?;
    let user: CompleteSimpleUser = mem_user.at(Some(time)).into();
    Ok(user)
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<GetUserOptions> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: GetUserOptions) -> Result<GetUserResult, GetUserError> {
    let state = &self.state.read().unwrap();

    let mem_user: Option<&MemUser> = state.get(&query.r#ref, query.time);

    match mem_user {
      None => Err(GetUserError::NotFound),
      Some(u) => {
        let user = u.at(query.time);
        Ok(match query.fields {
          UserFields::Complete => GetUserResult::Complete(user.into()),
          UserFields::CompleteIfSelf { self_user_id } => {
            if self_user_id == user.user.id {
              GetUserResult::Complete(user.into())
            } else {
              GetUserResult::Default(user.into())
            }
          }
          UserFields::Default => GetUserResult::Default(user.into()),
          UserFields::Short => GetUserResult::Short(user.into()),
        })
      }
    }
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<GetUserWithPassword> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: GetUserWithPassword) -> Result<UserWithPassword, GetUserWithPasswordError> {
    let state = &self.state.read().unwrap();

    let mem_user: Option<&MemUser> = state.get(&query.r#ref, Some(query.time));

    match mem_user {
      None => Err(GetUserWithPasswordError::NotFound(query.r#ref)),
      Some(u) => {
        let user = u.at(Some(query.time));
        let username = user.user.username.current_value().clone();
        let password = user.user.password.current_value().clone();
        let created_at = user.user.created_at;
        let deleted = user.user.deleted;
        let is_administrator = user.user.is_administrator;
        let short: ShortUser = user.into();
        Ok(UserWithPassword {
          id: short.id,
          created_at,
          deleted,
          is_administrator,
          display_name: short.display_name,
          username: UsernameVersions {
            current: UsernameVersion { value: username },
          },
          password,
        })
      }
    }
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<GetShortUserOptions> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: GetShortUserOptions) -> Result<ShortUser, GetShortUserError> {
    let state = &self.state.read().unwrap();
    let mem_user: Option<&MemUser> = state.get(&query.r#ref, query.time);
    match mem_user {
      Some(u) => Ok(ShortUser::from(u.at(query.time))),
      None => Err(GetShortUserError::NotFound(query.r#ref.clone())),
    }
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<UpdateUserOptions> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: UpdateUserOptions) -> Result<CompleteSimpleUser, UpdateUserError> {
    let mut state = self.state.write().unwrap();
    let user = state.update(query)?;
    Ok(user.at(None).into())
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<DeleteUser> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: DeleteUser) -> Result<CompleteSimpleUser, DeleteUserError> {
    let mut state = self.state.write().unwrap();
    let user = state.delete(cmd)?;
    Ok(user.at(None).into())
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<HardDeleteUser> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: HardDeleteUser) -> Result<(), HardDeleteUserError> {
    let mut state = self.state.write().unwrap();
    let _user = state.hard_delete(cmd)?;
    Ok(())
  }
}
#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<GetUserTos> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: GetUserTos) -> Result<UserWithTos, GetUserTosError> {
    let state = &self.state.read().unwrap();
    let mem_user: Option<&MemUser> = state.get(&UserRef::Id(query.r#ref), None);
    match mem_user {
      Some(u) => Ok(UserWithTos {
        id: u.id,
        is_tos_accepted: u.is_tos_accepted,
        acceptation_date: u.tos_acceptation_date,
      }),
      None => Ok(UserWithTos {
        id: query.r#ref.id,
        is_tos_accepted: false,
        acceptation_date: None,
      }),
    }
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<UpdateUserTosOptions> for MemUserStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, command: UpdateUserTosOptions) -> Result<(), UpdateUserTosError> {
    let mut state = self.state.write().unwrap();
    state
      .update(UpdateUserOptions {
        now: self.clock.clock().now(),
        actor: command.r#ref,
        r#ref: command.r#ref,
        skip_rate_limit: false,
        patch: UpdateUserPatch {
          display_name: SimplePatch::Skip,
          username: SimplePatch::Skip,
          password: SimplePatch::Skip,
        },
      })
      .map_err(|e| match e {
        UpdateUserError::NotFound(user_id) => UpdateUserTosError::NotFound(user_id),
        e => UpdateUserTosError::Other(WeakError::wrap(e)),
      })?;
    Ok(())
  }
}

#[cfg(test)]
mod test {
  use crate::mem::MemUserStore;
  use crate::test::TestApi;
  use eternaltwin_core::clock::VirtualClock;
  use eternaltwin_core::core::Instant;
  use eternaltwin_core::user::store::UserStore;
  use eternaltwin_core::uuid::Uuid4Generator;
  use std::sync::Arc;

  fn make_test_api() -> TestApi<Arc<VirtualClock>, Arc<dyn UserStore>> {
    let clock = Arc::new(VirtualClock::new(Instant::ymd_hms(2020, 1, 1, 0, 0, 0)));
    let uuid_generator = Arc::new(Uuid4Generator);
    let user_store: Arc<dyn UserStore> = Arc::new(MemUserStore::new(clock.clone(), uuid_generator));

    TestApi { clock, user_store }
  }

  test_user_store!(|| make_test_api());
}
