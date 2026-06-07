use async_trait::async_trait;
use eternaltwin_core::auth::SessionId;
use eternaltwin_core::auth::store::RawSession;
use eternaltwin_core::auth::store::create_session::CreateSession;
use eternaltwin_core::auth::store::create_validated_email_verification::CreateValidatedEmailVerification;
use eternaltwin_core::auth::store::delete_all_sessions::DeleteAllSessions;
use eternaltwin_core::auth::store::get_and_touch_session::GetAndTouchSession;
use eternaltwin_core::clock::{Clock, ClockRef};
use eternaltwin_core::core::{FinitePeriod, Handler, Instant};
use eternaltwin_core::types::WeakError;
use eternaltwin_core::uuid::{UuidGenerator, UuidGeneratorRef};
use std::collections::HashMap;
use std::sync::RwLock;

struct StoreState {
  sessions: HashMap<SessionId, RawSession>,
}

impl StoreState {
  fn new() -> Self {
    Self {
      sessions: HashMap::new(),
    }
  }

  pub(crate) fn create_session(
    &mut self,
    uuid_generator: &(impl UuidGenerator + ?Sized),
    cmd: CreateSession,
  ) -> Result<RawSession, WeakError> {
    let session_id = SessionId::from_uuid(uuid_generator.next());
    let session = RawSession {
      id: session_id,
      user: cmd.user,
      period: FinitePeriod::new(cmd.now, cmd.now + cmd.duration),
      creation_ip: cmd.ip,
      atime: cmd.now,
    };
    self.sessions.insert(session_id, session.clone());
    Ok(session)
  }

  pub(crate) fn get_and_touch_session(
    &mut self,
    now: Instant,
    cmd: GetAndTouchSession,
  ) -> Result<Option<RawSession>, WeakError> {
    let session = self.sessions.get_mut(&cmd.session);
    match session {
      None => Ok(None),
      Some(session) => {
        session.atime = now;
        Ok(Some(session.clone()))
      }
    }
  }

  pub(crate) fn delete_all_sessions(&mut self, cmd: DeleteAllSessions) {
    self.sessions.retain(|_sid, session| session.user == cmd.user);
  }
}

pub struct MemAuthStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  clock: TyClock,
  uuid_generator: TyUuidGenerator,
  state: RwLock<StoreState>,
}

impl<TyClock, TyUuidGenerator> MemAuthStore<TyClock, TyUuidGenerator>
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
impl<TyClock, TyUuidGenerator> Handler<CreateValidatedEmailVerification> for MemAuthStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, _options: CreateValidatedEmailVerification) -> Result<(), WeakError> {
    eprintln!("Warning: MemAuthStore#create_validated_email_verification is a no-op stub");
    Ok(())
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<CreateSession> for MemAuthStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: CreateSession) -> Result<RawSession, WeakError> {
    let mut state = self.state.write().unwrap();
    state.create_session(self.uuid_generator.uuid_generator(), cmd)
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<GetAndTouchSession> for MemAuthStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: GetAndTouchSession) -> Result<Option<RawSession>, WeakError> {
    let now = self.clock.clock().now();
    let mut state = self.state.write().unwrap();
    state.get_and_touch_session(now, cmd)
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<DeleteAllSessions> for MemAuthStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: DeleteAllSessions) -> Result<(), WeakError> {
    let mut state = self.state.write().unwrap();
    state.delete_all_sessions(cmd);
    Ok(())
  }
}

#[cfg(test)]
mod test {
  use crate::mem::MemAuthStore;
  use crate::test::TestApi;
  use eternaltwin_core::auth::store::AuthStore;
  use eternaltwin_core::clock::VirtualClock;
  use eternaltwin_core::core::Instant;
  use eternaltwin_core::user::store::UserStore;
  use eternaltwin_core::uuid::Uuid4Generator;
  use eternaltwin_user_store::mem::MemUserStore;
  use std::sync::Arc;

  fn make_test_api() -> TestApi<Arc<dyn AuthStore>, Arc<VirtualClock>, Arc<dyn UserStore>> {
    let clock = Arc::new(VirtualClock::new(Instant::ymd_hms(2020, 1, 1, 0, 0, 0)));
    let auth_store: Arc<dyn AuthStore> = Arc::new(MemAuthStore::new(Arc::clone(&clock), Uuid4Generator));
    let user_store: Arc<dyn UserStore> = Arc::new(MemUserStore::new(Arc::clone(&clock), Uuid4Generator));

    TestApi {
      auth_store,
      clock,
      user_store,
    }
  }

  test_dinoparc_store!(|| make_test_api());
}
