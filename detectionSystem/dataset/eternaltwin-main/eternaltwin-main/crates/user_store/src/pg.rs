use async_trait::async_trait;
use eternaltwin_core::api::SyncRef;
use eternaltwin_core::clock::{Clock, ClockRef};
use eternaltwin_core::core::{Handler, Instant, PeriodLower, RawUserDot, SecretString};
use eternaltwin_core::email::{EmailAddress, touch_email_address};
use eternaltwin_core::opentelemetry::TraceParent;
use eternaltwin_core::password::PasswordHash;
use eternaltwin_core::patch::SimplePatch;
use eternaltwin_core::types::WeakError;
use eternaltwin_core::user::event::UserEvent;
use eternaltwin_core::user::event::user_disabled::UserDisabled;
use eternaltwin_core::user::event::user_enabled::UserEnabled;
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
use eternaltwin_core::user::store::update_user::{UpdateUserError, UpdateUserOptions};
use eternaltwin_core::user::store::update_user_tos::{UpdateUserTosError, UpdateUserTosOptions};
use eternaltwin_core::user::store::upsert_seed_user::{UpsertSeedUserError, UpsertSeedUserOptions};
use eternaltwin_core::user::{
  CompleteSimpleUser, ShortUser, USER_DISPLAY_NAME_LOCK_DURATION, USER_PASSWORD_LOCK_DURATION, USERNAME_LOCK_DURATION,
  UserDisplayName, UserDisplayNameVersion, UserDisplayNameVersions, UserFields, UserId, UserIdRef, UserRef, Username,
  UsernameVersion, UsernameVersions,
};
use eternaltwin_core::uuid::{UuidGenerator, UuidGeneratorRef};
use opentelemetry::KeyValue;
use opentelemetry::trace::{Span, Tracer};
use opentelemetry_semantic_conventions::attribute as otel_attrs;
use sqlx::postgres::PgPool;
use sqlx::{Executor, Postgres};

pub struct PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyUuidGenerator: UuidGeneratorRef,
{
  clock: TyClock,
  database: TyDatabase,
  database_secret: SecretString,
  tracer: TyTracer,
  uuid_generator: TyUuidGenerator,
}

impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer,
  TyUuidGenerator: UuidGeneratorRef,
{
  pub fn new(
    clock: TyClock,
    database: TyDatabase,
    database_secret: SecretString,
    tracer: TyTracer,
    uuid_generator: TyUuidGenerator,
  ) -> Self {
    Self {
      clock,
      database,
      database_secret,
      tracer,
      uuid_generator,
    }
  }

  async fn insert_event<'e, 'c: 'e, E>(
    &self,
    db: E,
    now: Instant,
    target: UserIdRef,
    actor: Option<UserIdRef>,
    span: Option<TraceParent>,
    event: &UserEvent,
  ) -> Result<(), WeakError>
  where
    E: 'e + Executor<'c, Database = Postgres>,
  {
    let id = self.uuid_generator.uuid_generator().next();

    let (kind, payload) = match event {
      UserEvent::UserDisabled(ev) => ("UserDisabled", serde_json::to_vec(ev).map_err(WeakError::wrap)?),
      UserEvent::UserEnabled(ev) => ("UserEnabled", serde_json::to_vec(ev).map_err(WeakError::wrap)?),
      ev => return Err(WeakError::new(format!("unexpected event {ev:?}"))),
    };

    // language=PostgreSQL
    let res = sqlx::query(
      r"
    insert into user_event(user_event_id4, time, target, actor, span, payload_kind, payload_version, payload)
    values ($1::user_event_id, $2::instant, $3::user_id, $4::user_id, $5::opentelemetry_trace_parent_bytes, $6::user_event_kind, 1, pgp_sym_encrypt_bytea($7::bytea, $8::text)::bytea);
    ",
    )
      .bind(id)
      .bind(now)
      .bind(target.id)
      .bind(actor.map(|a| a.id))
      .bind(span)
      .bind(kind)
      .bind(payload)
      .bind(self.database_secret.as_str())
      .execute(db)
      .await
      .map_err(WeakError::wrap)?;
    assert_eq!(res.rows_affected(), 1);
    Ok(())
  }

  async fn get_complete_user<'e, 'c: 'e, E>(
    &self,
    db: E,
    time: Instant,
    r#ref: &UserRef,
    skip_deleted: bool,
  ) -> Result<CompleteSimpleUser, GetUserError>
  where
    E: 'e + Executor<'c, Database = Postgres>,
  {
    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      user_id: UserId,
      period: PeriodLower,
      is_administrator: bool,
      display_name: UserDisplayName,
      username: Option<Username>,
      has_password: bool,
    }

    let mut ref_id: Option<UserId> = None;
    let mut ref_username: Option<Username> = None;
    let mut ref_email: Option<EmailAddress> = None;
    match r#ref {
      UserRef::Id(r) => ref_id = Some(r.id),
      UserRef::Username(r) => ref_username = Some(r.username.clone()),
      UserRef::Email(r) => ref_email = Some(r.email.clone()),
    }
    if ref_email.is_some() {
      return Err(GetUserError::NotFound);
    }

    let mut span = self.tracer.build(
      self
        .tracer
        .span_builder("SELECT eternaltwin.users")
        .with_attributes([KeyValue::new(otel_attrs::DB_SYSTEM_NAME, "postgresql")]),
    );
    // language=PostgreSQL
    let row = sqlx::query_as::<_, Row>(
      r#"
        WITH current_username AS (
          SELECT user_id, username FROM user_username_history WHERE period @> $1::INSTANT
        )
        SELECT u.user_id, u.period, u.is_administrator, uh.display_name, uh.password IS NOT NULL AS has_password, cu.username
        FROM users AS u
          INNER JOIN users_history AS uh USING (user_id)
          LEFT OUTER JOIN current_username AS cu USING (user_id)
        WHERE (user_id = $2::USER_ID OR cu.username = $3::USERNAME)
          AND ($4::BOOLEAN OR u.period @> $1::INSTANT)
          AND (uh.period @> $1::INSTANT OR ($4::BOOLEAN AND uh._is_current));
      "#,
    )
      .bind(time)
      .bind(ref_id)
      .bind(ref_username)
      .bind(!skip_deleted)
      .fetch_optional(db)
      .await.map_err(GetUserError::other)?;
    span.end();

    let row: Row = if let Some(r) = row {
      r
    } else {
      return Err(GetUserError::NotFound);
    };

    let user: CompleteSimpleUser = CompleteSimpleUser {
      id: row.user_id,
      display_name: UserDisplayNameVersions {
        current: UserDisplayNameVersion {
          value: row.display_name,
        },
      },
      is_administrator: row.is_administrator,
      created_at: row.period.start(),
      deleted_at: row.period.end(),
      username: row.username,
      email_address: None,
      has_password: row.has_password,
    };

    Ok(user)
  }
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum PgUpsertSeedUserError {
  #[error("failed to create transaction")]
  CreateTx(#[source] WeakError),
  #[error("failed to retrieve current user data")]
  GetUser(#[source] WeakError),
  #[error("failed to update `is_administrator` flag")]
  UpdateIsAdminsitrator(#[source] WeakError),
  #[error("failed to insert user")]
  InsertUser(#[source] WeakError),
  #[error("failed to set user history")]
  SetUserHistory(#[source] WeakError),
  #[error("failed to touch email address")]
  TouchEmail(#[source] WeakError),
  #[error("failed to delete old username")]
  DeleteUsername(#[source] WeakError),
  #[error("failed to insert new username")]
  InsertUsername(#[source] WeakError),
  #[error("failed to commmit transaction")]
  CommitTx(#[source] WeakError),
}

impl From<PgUpsertSeedUserError> for UpsertSeedUserError {
  fn from(value: PgUpsertSeedUserError) -> Self {
    Self::Other(WeakError::wrap(value))
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<EnableUser>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: EnableUser) -> Result<EnableUserSummary, EnableUserError> {
    let mut tx = self.database.begin().await.map_err(EnableUserError::other)?;

    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      period: PeriodLower,
      deleted_by: Option<UserId>,
    }

    // language=PostgreSQL
    let row = sqlx::query_as::<_, Row>(
      r#"
        select period, deleted_by
        from users
        where user_id = $1::user_id;
      "#,
    )
    .bind(cmd.r#ref.id)
    .fetch_optional(&*self.database)
    .await
    .map_err(EnableUserError::other)?;

    let row: Row = match row {
      Some(r) => r,
      None => return Err(EnableUserError::UserNotFound(cmd.r#ref)),
    };

    let mut username_res: Result<(), UserIdRef> = Ok(());
    if let Some(deleted_at) = row.period.end() {
      // language=PostgreSQL
      let res = sqlx::query(
        r"
      UPDATE users AS u
      SET
        period = PERIOD(LOWER(u.period), null),
        enabled = enabled + period_multirange(PERIOD($2::INSTANT, null)),
        deleted_by = null
      WHERE u.user_id = $3::USER_ID AND not upper_inf(u.period)
      RETURNING user_id;
      ",
      )
      .bind(cmd.now)
      .bind(deleted_at)
      .bind(cmd.r#ref.id)
      .execute(&mut *tx)
      .await
      .map_err(EnableUserError::other)?;
      assert!(res.rows_affected() == 1);
      self
        .insert_event(
          &mut *tx,
          deleted_at,
          cmd.r#ref,
          row.deleted_by.map(UserIdRef::new),
          cmd.span,
          &UserEvent::UserDisabled(UserDisabled),
        )
        .await
        .map_err(EnableUserError::other)?;
      self
        .insert_event(
          &mut *tx,
          cmd.now,
          cmd.r#ref,
          Some(cmd.actor),
          cmd.span,
          &UserEvent::UserEnabled(UserEnabled),
        )
        .await
        .map_err(EnableUserError::other)?;

      // language=PostgreSQL
      let username = sqlx::query_as::<_, (Username,)>(
        r#"
        select username
        from user_username_history
        where user_id = $1::user_id AND period @> $2::instant;
      "#,
      )
      .bind(cmd.r#ref.id)
      .bind(deleted_at)
      .fetch_optional(&*self.database)
      .await
      .map_err(EnableUserError::other)?;

      if let Some((username,)) = username {
        // language=PostgreSQL
        let cur_user = sqlx::query_as::<_, (UserId,)>(
          r#"
        select user_id
        from user_username_history
        where username = $1::username AND period @> $2::instant;
      "#,
        )
        .bind(&username)
        .bind(cmd.now)
        .fetch_optional(&*self.database)
        .await
        .map_err(EnableUserError::other)?;
        match cur_user {
          None => {
            // language=PostgreSQL
            let (written_user,) = sqlx::query_as::<_, (UserId,)>(
              r"
          INSERT
          INTO user_username_history(period, user_id, username, created_by, deleted_by)
          VALUES (
            PERIOD($1::INSTANT, NULL), $2::USER_ID, $3::USERNAME, $2::USER_ID, NULL
          )
          RETURNING user_id;
        ",
            )
            .bind(cmd.now)
            .bind(cmd.r#ref.id)
            .bind(username)
            .fetch_one(&mut *tx)
            .await
            .map_err(EnableUserError::other)?;
            debug_assert_eq!(written_user, cmd.r#ref.id);
          }
          Some((cur_user,)) => {
            username_res = Err(UserIdRef::new(cur_user));
          }
        }
      }
    }

    let res: CompleteSimpleUser = self
      .get_complete_user(&mut *tx, cmd.now, &UserRef::Id(cmd.r#ref), true)
      .await
      .map_err(EnableUserError::other)?;

    tx.commit().await.map_err(EnableUserError::other)?;

    Ok(EnableUserSummary {
      deleted_at: row.period.end(),
      current: res,
      username: username_res,
    })
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<CreateUserOptions>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: CreateUserOptions) -> Result<CompleteSimpleUser, CreateUserError> {
    let user_id = UserId::from_uuid(self.uuid_generator.uuid_generator().next());
    let now = cmd.now;

    let mut tx = self.database.begin().await.map_err(CreateUserError::other)?;

    let row = {
      let email_hash = match &cmd.email {
        Some(email) => Some(
          touch_email_address(
            &mut tx,
            &self.database_secret,
            &email.to_raw(),
            self.clock.clock().now(),
          )
          .await
          .map_err(CreateUserError::other)?,
        ),
        None => None,
      };

      let r = {
        #[derive(Debug, sqlx::FromRow)]
        struct Row {
          period: PeriodLower,
          is_administrator: bool,
        }
        // language=PostgreSQL
        sqlx::query_as::<_, Row>(
          r"
          WITH administrator_exists AS (SELECT 1 FROM users WHERE is_administrator)
          INSERT
          INTO users(user_id, period, enabled, is_administrator)
          VALUES (
            $1::USER_ID, PERIOD($2::INSTANT, NULL), period_multirange(PERIOD($2::INSTANT, NULL)), (NOT EXISTS(SELECT 1 FROM administrator_exists))
          )
          RETURNING period, is_administrator;
        ",
        )
        .bind(user_id)
        .bind(now)
        .fetch_one(&mut *tx)
        .await
        .map_err(CreateUserError::other)?
      };
      {
        #[derive(Debug, sqlx::FromRow)]
        struct Row {
          user_id: UserId,
        }
        // language=PostgreSQL
        let row = sqlx::query_as::<_, Row>(
          r"
          INSERT
          INTO users_history(user_id, period, _is_current, updated_by, display_name, email, password)
          VALUES (
            $1::USER_ID, PERIOD($2::INSTANT, NULL), TRUE, $1::USER_ID, $3::USER_DISPLAY_NAME, $4::EMAIL_ADDRESS_HASH, pgp_sym_encrypt_bytea($5::PASSWORD_HASH, $6::TEXT)
          )
          RETURNING user_id;
        ",
        )
          .bind(user_id)
          .bind(now)
          .bind(&cmd.display_name)
          .bind(email_hash)
          .bind(cmd.password.as_ref())
          .bind(self.database_secret.as_str())
          .fetch_one(&mut *tx)
          .await.map_err(CreateUserError::other)?;
        debug_assert_eq!(row.user_id, user_id);
      }
      if let Some(username) = cmd.username.as_ref() {
        #[derive(Debug, sqlx::FromRow)]
        struct Row {
          user_id: UserId,
        }
        // language=PostgreSQL
        let row = sqlx::query_as::<_, Row>(
          r"
          INSERT
          INTO user_username_history(period, user_id, username, created_by, deleted_by)
          VALUES (
            PERIOD($1::INSTANT, NULL), $2::USER_ID, $3::USERNAME, $2::USER_ID, NULL
          )
          RETURNING user_id;
        ",
        )
        .bind(now)
        .bind(user_id)
        .bind(username)
        .fetch_one(&mut *tx)
        .await
        .map_err(CreateUserError::other)?;
        debug_assert_eq!(row.user_id, user_id);
      }
      r
    };
    tx.commit().await.map_err(CreateUserError::other)?;

    let user = CompleteSimpleUser {
      id: user_id,
      display_name: UserDisplayNameVersions {
        current: UserDisplayNameVersion {
          value: cmd.display_name.clone(),
        },
      },
      is_administrator: row.is_administrator,
      created_at: row.period.start(),
      deleted_at: row.period.end(),
      username: cmd.username.clone(),
      email_address: None,
      has_password: cmd.password.is_some(),
    };

    Ok(user)
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<UpsertSeedUserOptions>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: UpsertSeedUserOptions) -> Result<CompleteSimpleUser, UpsertSeedUserError> {
    let mut tx = self
      .database
      .begin()
      .await
      .map_err(WeakError::wrap)
      .map_err(PgUpsertSeedUserError::CreateTx)?;
    let now = cmd.now;

    let old_user = get_user_with_password(
      &mut *tx,
      &self.database_secret,
      GetUserWithPassword {
        r#ref: cmd.r#ref.clone(),
        fields: UserFields::Short,
        time: now,
        skip_deleted: false,
      },
    )
    .await;
    let old_user = match old_user {
      Ok(user) => Some(user),
      Err(GetUserError::NotFound) => None,
      Err(e) => {
        let e = PgUpsertSeedUserError::GetUser(WeakError::wrap(e));
        return Err(UpsertSeedUserError::Other(WeakError::wrap(e)));
      }
    };
    let email_hash = match &cmd.email {
      Some(email) => Some(
        touch_email_address(
          &mut tx,
          &self.database_secret,
          &email.to_raw(),
          self.clock.clock().now(),
        )
        .await
        .map_err(WeakError::wrap)
        .map_err(PgUpsertSeedUserError::TouchEmail)?,
      ),
      None => None,
    };

    if email_hash.is_some() {
      return Err(UpsertSeedUserError::Other(WeakError::new(
        "not supported: seed user with email",
      )));
    }

    let res = match old_user {
      Some(old_user) => {
        let user_ref = UserIdRef::new(old_user.id);

        if old_user.is_administrator != cmd.is_administrator {
          // language=PostgreSQL
          let res = sqlx::query(
            r"
                UPDATE users
                SET is_administrator = $1::boolean
                WHERE user_id = $2::user_id;
              ",
          )
          .bind(cmd.is_administrator)
          .bind(user_ref.id)
          .execute(&mut *tx)
          .await
          .map_err(WeakError::wrap)
          .map_err(PgUpsertSeedUserError::UpdateIsAdminsitrator)?;
          assert_eq!(res.rows_affected(), 1);
        }

        if old_user.display_name.current.value != cmd.display_name || old_user.password != cmd.password {
          let display_name = SimplePatch::Set(cmd.display_name.clone());
          let password = SimplePatch::Set(cmd.password.clone());
          set_user_history(
            &mut *tx,
            &self.database_secret,
            now,
            user_ref,
            user_ref,
            &display_name,
            &password,
          )
          .await
          .map_err(PgUpsertSeedUserError::SetUserHistory)?;
        }
        if old_user.username.current.value != cmd.username {
          if old_user.username.current.value.is_some() {
            delete_username(&mut *tx, now, user_ref, user_ref)
              .await
              .map_err(PgUpsertSeedUserError::DeleteUsername)?;
          }
          if let Some(username) = &cmd.username {
            insert_username(&mut *tx, now, user_ref, user_ref, username)
              .await
              .map_err(PgUpsertSeedUserError::InsertUsername)?;
          }
        }
        CompleteSimpleUser {
          id: user_ref.id,
          display_name: UserDisplayNameVersions {
            current: UserDisplayNameVersion {
              value: cmd.display_name.clone(),
            },
          },
          is_administrator: cmd.is_administrator,
          created_at: old_user.created_at,
          deleted_at: old_user.deleted.map(|d| d.time),
          username: cmd.username.clone(),
          email_address: None,
          has_password: cmd.password.is_some(),
        }
      }
      None => {
        let user_ref = match cmd.r#ref {
          UserRef::Id(r) => r,
          _ => UserIdRef::new(UserId::from_uuid(self.uuid_generator.uuid_generator().next())),
        };
        {
          // language=PostgreSQL
          let res = sqlx::query(
            r"
          INSERT
          INTO users(user_id, period, enabled, is_administrator)
          VALUES (
            $1::USER_ID, PERIOD($2::INSTANT, NULL), period_multirange(PERIOD($2::INSTANT, NULL)), $3::BOOLEAN
          );
        ",
          )
          .bind(user_ref.id)
          .bind(now)
          .bind(cmd.is_administrator)
          .execute(&mut *tx)
          .await
          .map_err(WeakError::wrap)
          .map_err(PgUpsertSeedUserError::InsertUser)?;
          assert_eq!(res.rows_affected(), 1);
        }
        set_user_history(
          &mut *tx,
          &self.database_secret,
          now,
          user_ref,
          user_ref,
          &SimplePatch::Set(cmd.display_name.clone()),
          &SimplePatch::Set(cmd.password.clone()),
        )
        .await
        .map_err(PgUpsertSeedUserError::SetUserHistory)?;
        if let Some(username) = &cmd.username {
          insert_username(&mut *tx, now, user_ref, user_ref, username)
            .await
            .map_err(PgUpsertSeedUserError::InsertUsername)?;
        }
        CompleteSimpleUser {
          id: user_ref.id,
          display_name: UserDisplayNameVersions {
            current: UserDisplayNameVersion {
              value: cmd.display_name.clone(),
            },
          },
          is_administrator: cmd.is_administrator,
          created_at: now,
          deleted_at: None,
          username: cmd.username.clone(),
          email_address: None,
          has_password: cmd.password.is_some(),
        }
      }
    };
    tx.commit()
      .await
      .map_err(WeakError::wrap)
      .map_err(PgUpsertSeedUserError::CommitTx)?;

    Ok(res)
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<GetUserOptions>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: GetUserOptions) -> Result<GetUserResult, GetUserError> {
    let time = query.time.unwrap_or_else(|| self.clock.clock().now());

    let user = self
      .get_complete_user(&*self.database, time, &query.r#ref, query.skip_deleted)
      .await?;

    let user = match query.fields {
      UserFields::Complete => GetUserResult::Complete(user),
      UserFields::CompleteIfSelf { self_user_id } => {
        if self_user_id == user.id {
          GetUserResult::Complete(user)
        } else {
          GetUserResult::Default(user.into())
        }
      }
      UserFields::Default => GetUserResult::Default(user.into()),
      UserFields::Short => GetUserResult::Short(user.into()),
    };

    Ok(user)
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<GetUserWithPassword>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: GetUserWithPassword) -> Result<UserWithPassword, GetUserWithPasswordError> {
    match get_user_with_password(&*self.database, &self.database_secret, query.clone()).await {
      Ok(u) => Ok(u),
      Err(GetUserError::NotFound) => Err(GetUserWithPasswordError::NotFound(query.r#ref)),
      Err(GetUserError::Other(e)) => Err(GetUserWithPasswordError::Other(e)),
    }
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<GetShortUserOptions>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: GetShortUserOptions) -> Result<ShortUser, GetShortUserError> {
    let time = query.time.unwrap_or_else(|| self.clock.clock().now());

    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      user_id: UserId,
      period: PeriodLower,
      display_name: UserDisplayName,
    }

    let mut ref_id: Option<UserId> = None;
    let mut ref_username: Option<Username> = None;
    let mut ref_email: Option<EmailAddress> = None;
    match &query.r#ref {
      UserRef::Id(r) => ref_id = Some(r.id),
      UserRef::Username(r) => ref_username = Some(r.username.clone()),
      UserRef::Email(r) => ref_email = Some(r.email.clone()),
    }
    if ref_email.is_some() {
      return Err(GetShortUserError::NotFound(query.r#ref.clone()));
    }

    // language=PostgreSQL
    let row = sqlx::query_as::<_, Row>(
      r#"
        WITH current_username AS (
          SELECT user_id, username FROM user_username_history WHERE period @> $1::INSTANT
        )
        SELECT u.user_id, u.period, uh.display_name
        FROM users AS u
          INNER JOIN users_history AS uh USING (user_id)
          LEFT OUTER JOIN current_username AS cu USING (user_id)
        WHERE (user_id = $2::USER_ID OR cu.username = $3::USERNAME)
          AND ($4::BOOLEAN OR u.period @> $1::INSTANT)
          AND (uh.period @> $1::INSTANT OR ($4::BOOLEAN AND uh._is_current));
      "#,
    )
    .bind(time)
    .bind(ref_id)
    .bind(ref_username)
    .bind(!query.skip_deleted)
    .fetch_optional(&*self.database)
    .await
    .map_err(WeakError::wrap)?;

    let row: Row = if let Some(r) = row {
      r
    } else {
      return Err(GetShortUserError::NotFound(query.r#ref.clone()));
    };

    if row.period.end().is_some() && query.skip_deleted {
      return Err(GetShortUserError::Other(WeakError::new(
        "assertion error: expected user to not be deleted",
      )));
    }

    let user = ShortUser {
      id: row.user_id,
      display_name: UserDisplayNameVersions {
        current: UserDisplayNameVersion {
          value: row.display_name,
        },
      },
    };

    Ok(user)
  }
}
#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<UpdateUserOptions>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: UpdateUserOptions) -> Result<CompleteSimpleUser, UpdateUserError> {
    let now = self.clock.clock().now();

    let mut tx = self.database.begin().await.map_err(UpdateUserError::other)?;

    if query.patch.display_name.is_set() {
      #[derive(Debug, sqlx::FromRow)]
      struct Row {
        start_time: Instant,
        // TODO: Skip if new is same as old
        // value: UserDisplayName,
        created_at: Instant,
      }

      // language=PostgreSQL
      let row = sqlx::query_as::<_, Row>(
        r"
        SELECT
          lower(cur.period) AS start_time,
          display_name AS value,
          lower(users.period) AS created_at
        FROM
          users_history AS cur
          INNER JOIN users USING (user_id)
        WHERE
          user_id = $1::USER_ID
          AND NOT EXISTS(
            SELECT 1
            FROM users_history AS next
            WHERE
              next.user_id = $1::USER_ID
              AND next.period >> cur.period
              AND NOT (next.display_name = cur.display_name)
          )
        ORDER BY start_time ASC
        LIMIT 1;
      ",
      )
      .bind(query.r#ref.id)
      .fetch_one(&mut *tx)
      .await
      .map_err(UpdateUserError::other)?;

      let lock_period = row.start_time..(row.start_time + USER_DISPLAY_NAME_LOCK_DURATION);
      // Do not lock the display name on creation
      if !query.skip_rate_limit && lock_period.start != row.created_at && lock_period.contains(&now) {
        return Err(UpdateUserError::LockedDisplayName(query.r#ref, lock_period.into(), now));
      }
    }

    if let SimplePatch::Set(new_username) = query.patch.username.as_ref() {
      // Note: when you have no username, you can always set the username immediately. Once set, it can't be changed
      // or removed until the lock expires.

      #[derive(Debug, sqlx::FromRow)]
      struct Row {
        period: PeriodLower,
        username: Username,
      }

      // language=PostgreSQL
      let row: Option<Row> = sqlx::query_as::<_, Row>(
        r"
        SELECT period, username
        FROM user_username_history AS uuh
        WHERE
          user_id = $2::USER_ID
          AND period @> $1::INSTANT;
      ",
      )
      .bind(now)
      .bind(query.r#ref.id)
      .fetch_optional(&mut *tx)
      .await
      .map_err(UpdateUserError::other)?;

      let changed = match &row {
        None => new_username.is_some(),
        Some(row) => {
          let changed = new_username.as_ref() != Some(&row.username);
          let lock_period = row.period.start()..(row.period.start() + USERNAME_LOCK_DURATION);
          if !query.skip_rate_limit && changed && lock_period.contains(&now) {
            return Err(UpdateUserError::LockedUsername(query.r#ref, lock_period.into(), now));
          }
          changed
        }
      };

      if changed {
        delete_username(&mut *tx, now, query.r#ref, query.actor)
          .await
          .map_err(UpdateUserError::other)?;
        if let Some(new_username) = new_username {
          insert_username(&mut *tx, now, query.r#ref, query.actor, new_username)
            .await
            .map_err(UpdateUserError::other)?;
        }
      }
    }

    if query.patch.password.is_set() {
      #[derive(Debug, sqlx::FromRow)]
      struct Row {
        start_time: Instant,
        value: Option<PasswordHash>,
      }

      // language=PostgreSQL
      let row = sqlx::query_as::<_, Row>(
        r"
        SELECT lower(period) AS start_time, password AS value FROM users_history AS cur
        WHERE
          user_id = $1::USER_ID
          AND NOT EXISTS(
            SELECT 1
            FROM users_history AS next
            WHERE
              next.user_id = $1::USER_ID
              AND next.period >> cur.period
              AND NOT ((next.password IS NULL AND cur.password IS NULL) OR (next.password IS NOT NULL AND cur.password IS NOT NULL AND next.password = cur.password))
          )
        ORDER BY start_time ASC
        LIMIT 1;
      ",
      )
        .bind(query.r#ref.id)
        .fetch_one(&mut *tx)
        .await
        .map_err(UpdateUserError::other)?;

      let lock_period = row.start_time..(row.start_time + USER_PASSWORD_LOCK_DURATION);
      if !query.skip_rate_limit && row.value.is_some() && lock_period.contains(&now) {
        return Err(UpdateUserError::LockedPassword(query.r#ref, lock_period.into(), now));
      }
    }
    set_user_history(
      &mut *tx,
      &self.database_secret,
      now,
      query.r#ref,
      query.actor,
      &query.patch.display_name,
      &query.patch.password,
    )
    .await
    .map_err(UpdateUserError::other)?;

    let row = {
      #[derive(Debug, sqlx::FromRow)]
      struct Row {
        user_id: UserId,
        period: PeriodLower,
        is_administrator: bool,
        display_name: UserDisplayName,
        username: Option<Username>,
        has_password: bool,
      }

      // language=PostgreSQL
      sqlx::query_as::<_, Row>(
        r"
      SELECT user_id, period, is_administrator, display_name, username, password IS NOT NULL as has_password
      FROM user_current
      WHERE user_id = $1::USER_ID;
      ",
      )
      .bind(query.r#ref.id)
      .fetch_one(&mut *tx)
      .await
      .map_err(UpdateUserError::other)?
    };

    tx.commit().await.map_err(UpdateUserError::other)?;

    let user: CompleteSimpleUser = CompleteSimpleUser {
      id: row.user_id,
      display_name: UserDisplayNameVersions {
        current: UserDisplayNameVersion {
          value: row.display_name,
        },
      },
      is_administrator: row.is_administrator,
      created_at: row.period.start(),
      deleted_at: row.period.end(),
      username: row.username,
      email_address: None,
      has_password: row.has_password,
    };

    Ok(user)
  }
}
#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<DeleteUser>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: DeleteUser) -> Result<CompleteSimpleUser, DeleteUserError> {
    let now = cmd.now;

    let mut tx = self.database.begin().await.map_err(DeleteUserError::other)?;

    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      user_id: UserId,
      period: PeriodLower,
      is_administrator: bool,
      display_name: UserDisplayName,
      has_password: bool,
      username: Option<Username>,
    }

    // language=PostgreSQL
    let row = sqlx::query_as::<_, Row>(
      r#"
        SELECT u.user_id, u.period, u.is_administrator, uh.display_name, uh.password IS NOT NULL AS has_password, uuh.username
        FROM users AS u
          INNER JOIN users_history AS uh USING (user_id)
          LEFT OUTER JOIN user_username_history AS uuh USING (user_id)
        WHERE user_id = $2::USER_ID
          AND uh._is_current
          AND upper_inf(uuh.period);
      "#,
    )
    .bind(now)
    .bind(cmd.user.id)
    .fetch_optional(&*self.database)
    .await.map_err(DeleteUserError::other)?;

    let row: Row = if let Some(r) = row {
      r
    } else {
      return Err(DeleteUserError::NotFound(cmd.user));
    };

    if row.period.end().is_some() {
      return Err(DeleteUserError::Gone(cmd.user));
    }

    {
      // language=PostgreSQL
      let res = sqlx::query(
        r"
      UPDATE users AS u
      SET
        period = PERIOD(LOWER(u.period), $1::INSTANT),
        enabled = enabled * period_multirange(PERIOD(LOWER(u.period), $1::INSTANT)),
        deleted_by = $3::USER_ID
      WHERE u.user_id = $2::USER_ID AND upper_inf(u.period)
      RETURNING user_id;
      ",
      )
      .bind(now)
      .bind(cmd.user.id)
      .bind(cmd.actor.id)
      .execute(&mut *tx)
      .await
      .map_err(DeleteUserError::other)?;
      assert!(res.rows_affected() == 1);
    }

    delete_username(&mut *tx, now, cmd.user, cmd.actor)
      .await
      .map_err(DeleteUserError::other)?;

    tx.commit().await.map_err(DeleteUserError::other)?;

    let user: CompleteSimpleUser = CompleteSimpleUser {
      id: row.user_id,
      display_name: UserDisplayNameVersions {
        current: UserDisplayNameVersion {
          value: row.display_name,
        },
      },
      is_administrator: row.is_administrator,
      created_at: row.period.start(),
      deleted_at: row.period.end(),
      username: row.username,
      email_address: None,
      has_password: row.has_password,
    };

    Ok(user)
  }
}
#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<HardDeleteUser>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: HardDeleteUser) -> Result<(), HardDeleteUserError> {
    // language=PostgreSQL
    let res = sqlx::query(
      r"
        DELETE
        FROM users
        WHERE user_id = $1::USER_ID;
    ",
    )
    .bind(cmd.user.id)
    .execute(&*self.database)
    .await
    .map_err(HardDeleteUserError::other)?;

    match res.rows_affected() {
      0 => Err(HardDeleteUserError::NotFound(cmd.user)),
      1 => Ok(()),
      _ => panic!("AssertionError: Expected 0 or 1 rows to be affected"),
    }
  }
}
#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<GetUserTos>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: GetUserTos) -> Result<UserWithTos, GetUserTosError> {
    let mut tx = self.database.begin().await.map_err(GetUserTosError::other)?;

    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      user_id: UserId,
      answer: bool,
      period: PeriodLower,
    }

    // language=PostgreSQL
    let row = sqlx::query_as::<_, Row>(
      r#"
        SELECT user_id, answer, period
        FROM tos_answer
        WHERE user_id = $1::USER_ID
        AND period @> $2::INSTANT;
      "#,
    )
    .bind(query.r#ref.id)
    .bind(query.time)
    .fetch_optional(&mut *tx)
    .await
    .map_err(GetUserTosError::other)?;

    let user_tos: UserWithTos;

    if let Some(row) = row {
      user_tos = UserWithTos {
        id: row.user_id,
        is_tos_accepted: row.answer,
        acceptation_date: Some(row.period.start()),
      }
    } else {
      user_tos = UserWithTos {
        id: query.r#ref.id,
        is_tos_accepted: false,
        acceptation_date: None,
      }
    }

    Ok(user_tos)
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyTracer, TyUuidGenerator> Handler<UpdateUserTosOptions>
  for PgUserStore<TyClock, TyDatabase, TyTracer, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyTracer: Tracer + Send + Sync,
  TyTracer::Span: Send + Sync,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: UpdateUserTosOptions) -> Result<(), UpdateUserTosError> {
    let mut tx = self.database.begin().await.map_err(UpdateUserTosError::other)?;

    // language=PostgreSQL
    let res = sqlx::query(
      r#"
        INSERT INTO tos_answer(period, user_id, answer)
        VALUES (PERIOD($1::INSTANT, NULL), $2::USER_ID, $3::boolean);
      "#,
    )
    .bind(cmd.now)
    .bind(cmd.r#ref.id)
    .bind(cmd.is_tos_accepted)
    .execute(&mut *tx)
    .await
    .map_err(UpdateUserTosError::other)?;

    tx.commit().await.map_err(UpdateUserTosError::other)?;

    assert!(res.rows_affected() == 1);

    Ok(())
  }
}

async fn get_user_with_password<'e, 'c: 'e, E>(
  db: E,
  db_secret: &SecretString,
  query: GetUserWithPassword,
) -> Result<UserWithPassword, GetUserError>
where
  E: 'e + Executor<'c, Database = Postgres>,
{
  #[derive(Debug, sqlx::FromRow)]
  struct Row {
    user_id: UserId,
    period: PeriodLower,
    deleted_by: Option<UserId>,
    is_administrator: bool,
    display_name: UserDisplayName,
    username: Option<Username>,
    password: Option<PasswordHash>,
  }

  let mut ref_id: Option<UserId> = None;
  let mut ref_username: Option<Username> = None;
  let mut ref_email: Option<EmailAddress> = None;
  match &query.r#ref {
    UserRef::Id(r) => ref_id = Some(r.id),
    UserRef::Username(r) => ref_username = Some(r.username.clone()),
    UserRef::Email(r) => ref_email = Some(r.email.clone()),
  }
  if ref_email.is_some() {
    return Err(GetUserError::NotFound);
  }

  // language=PostgreSQL
  let row = sqlx::query_as::<_, Row>(
    r#"
        WITH current_username AS (
          SELECT user_id, username FROM user_username_history WHERE period @> $2::INSTANT
        )
        SELECT u.user_id, u.period, u.deleted_by, u.is_administrator, uh.display_name, pgp_sym_decrypt_bytea(uh.password, $1::TEXT) AS password, cu.username
        FROM users AS u
          INNER JOIN users_history AS uh USING (user_id)
          LEFT OUTER JOIN current_username AS cu USING (user_id)
        WHERE (user_id = $3::USER_ID OR cu.username = $4::USERNAME)
          AND ($5::BOOLEAN OR u.period @> $2::INSTANT)
          AND (uh.period @> $2::INSTANT OR ($5::BOOLEAN AND uh._is_current));
      "#,
  )
    .bind(db_secret.as_str())
    .bind(query.time)
    .bind(ref_id)
    .bind(ref_username)
    .bind(!query.skip_deleted)
    .fetch_optional(db)
    .await.map_err(WeakError::wrap)?;

  let row: Row = if let Some(r) = row {
    r
  } else {
    return Err(GetUserError::NotFound);
  };

  if row.period.end().is_some() && query.skip_deleted {
    return Err(GetUserError::Other(WeakError::new(
      "assertion error: expected user to not be deleted".to_string(),
    )));
  }

  let user = UserWithPassword {
    id: row.user_id,
    created_at: row.period.start(),
    deleted: match (row.period.end(), row.deleted_by) {
      (Some(time), Some(user)) => Some(RawUserDot {
        time,
        user: user.into(),
      }),
      (None, None) => None,
      _ => panic!("data consistency error: expected `upper(period)` and `deleted_by` to have same nullability"),
    },
    is_administrator: row.is_administrator,
    display_name: UserDisplayNameVersions {
      current: UserDisplayNameVersion {
        value: row.display_name,
      },
    },
    username: UsernameVersions {
      current: UsernameVersion { value: row.username },
    },
    password: row.password,
  };

  Ok(user)
}

async fn delete_username<'e, 'c: 'e, E>(db: E, now: Instant, user: UserIdRef, actor: UserIdRef) -> Result<(), WeakError>
where
  E: 'e + Executor<'c, Database = Postgres>,
{
  // language=PostgreSQL
  let res = sqlx::query(
    r"
    UPDATE user_username_history
    SET period = PERIOD(LOWER(period), $1::INSTANT),
      deleted_by = $3::USER_ID
    WHERE user_id = $2::USER_ID
      AND period @> $1::INSTANT;
    ",
  )
  .bind(now)
  .bind(user.id)
  .bind(actor.id)
  .execute(db)
  .await
  .map_err(WeakError::wrap)?;
  assert!(res.rows_affected() <= 1);
  Ok(())
}

async fn insert_username<'e, 'c: 'e, E>(
  db: E,
  now: Instant,
  user: UserIdRef,
  actor: UserIdRef,
  username: &Username,
) -> Result<(), WeakError>
where
  E: 'e + Executor<'c, Database = Postgres>,
{
  // language=PostgreSQL
  let res = sqlx::query(
    r"
    INSERT INTO user_username_history(period, user_id, username, created_by, deleted_by)
    VALUES (PERIOD($1::INSTANT, NULL), $2::USER_ID, $4::USERNAME, $3::USER_ID, NULL);
    ",
  )
  .bind(now)
  .bind(user.id)
  .bind(actor.id)
  .bind(username)
  .execute(db)
  .await
  .map_err(WeakError::wrap)?;
  assert_eq!(res.rows_affected(), 1);
  Ok(())
}

async fn set_user_history<'e, 'c: 'e, E>(
  db: E,
  db_secret: &SecretString,
  now: Instant,
  user: UserIdRef,
  actor: UserIdRef,
  display_name: &SimplePatch<UserDisplayName>,
  password: &SimplePatch<Option<PasswordHash>>,
) -> Result<(), WeakError>
where
  E: 'e + Executor<'c, Database = Postgres>,
{
  let (set_display_name, display_name) = match display_name {
    SimplePatch::Skip => (false, None),
    SimplePatch::Set(new_display_name) => (true, Some(new_display_name)),
  };
  let (set_password, password) = match password {
    SimplePatch::Skip => (false, None),
    SimplePatch::Set(new_password) => (true, new_password.as_ref()),
  };

  #[derive(Debug, sqlx::FromRow)]
  #[allow(unused)]
  struct Row {
    period: PeriodLower,
    user_id: UserId,
    _is_current: Option<bool>,
    display_name: UserDisplayName,
    password: Option<PasswordHash>,
  }

  // language=PostgreSQL
  let rows = sqlx::query_as::<_, Row>(
    r"
      with
        input_row(time, user_id, is_display_name_update, new_display_name, is_password_update, new_password) as (values(
          $1::instant, $2::user_id, $4::BOOLEAN, $5::USER_DISPLAY_NAME, $6::BOOLEAN, pgp_sym_encrypt_bytea($7::PASSWORD_HASH, $8::TEXT)
        )),
        prev_row as (
          select period, i.user_id, display_name, password
          from input_row as i left outer join users_history as uh
            on uh.user_id = i.user_id and uh._is_current
        ),
        new_row as (
          select
            period(i.time, null) as period,
            i.user_id as user_id,
            true as _is_current,
            $3::user_id as updated_by,
            case when i.is_display_name_update then i.new_display_name else pr.display_name end as display_name,
            case when i.is_password_update then i.new_password else pr.password end as password
          from input_row as i left outer join prev_row as pr using (user_id)
        ),
        invalidated_row as (
          update users_history
          set period = period(lower(period), $1::instant), _is_current = null
          where (period, user_id) in (select period, user_id from prev_row)
          returning period, user_id, _is_current, display_name, password
        ),
        inserted_row as (
          insert into users_history(period, user_id, _is_current, updated_by, display_name, password)
          select * from new_row
          returning period, user_id, _is_current, display_name, password
        )
      select * from invalidated_row
      union all
      select * from inserted_row;
      ",
  )
  .bind(now)
  .bind(user.id)
  .bind(actor.id)
  .bind(set_display_name)
  .bind(display_name)
  .bind(set_password)
  .bind(password)
  .bind(db_secret.as_str())
  .fetch_all(db)
  .await
  .map_err( WeakError::wrap)?;
  assert!(rows.len() <= 2);

  Ok(())
}

#[cfg(test)]
mod test {
  use super::PgUserStore;
  use crate::test::TestApi;
  use eternaltwin_core::clock::VirtualClock;
  use eternaltwin_core::core::{Instant, SecretString};
  use eternaltwin_core::user::store::UserStore;
  use eternaltwin_core::uuid::Uuid4Generator;
  use eternaltwin_db_schema::force_create_latest;
  use opentelemetry::trace::TracerProvider;
  use opentelemetry::trace::noop::NoopTracerProvider;
  use serial_test::serial;
  use sqlx::PgPool;
  use sqlx::postgres::{PgConnectOptions, PgPoolOptions};
  use std::sync::Arc;

  async fn make_test_api() -> TestApi<Arc<VirtualClock>, Arc<dyn UserStore>> {
    let config = eternaltwin_config::Config::for_test();
    let tracer_provider = NoopTracerProvider::new();
    let tracer = tracer_provider.tracer("user_store_test");

    let admin_database: PgPool = PgPoolOptions::new()
      .max_connections(5)
      .connect_with(
        PgConnectOptions::new()
          .host(&config.postgres.host.value)
          .port(config.postgres.port.value)
          .database(&config.postgres.name.value)
          .username(&config.postgres.admin_user.value)
          .password(&config.postgres.admin_password.value),
      )
      .await
      .unwrap();
    force_create_latest(&admin_database, true).await.unwrap();
    admin_database.close().await;

    let database: PgPool = PgPoolOptions::new()
      .max_connections(5)
      .connect_with(
        PgConnectOptions::new()
          .host(&config.postgres.host.value)
          .port(config.postgres.port.value)
          .database(&config.postgres.name.value)
          .username(&config.postgres.user.value)
          .password(&config.postgres.password.value),
      )
      .await
      .unwrap();
    let database = Arc::new(database);

    let clock = Arc::new(VirtualClock::new(Instant::ymd_hms(2020, 1, 1, 0, 0, 0)));
    let uuid_generator = Arc::new(Uuid4Generator);
    let database_secret = SecretString::new("dev_secret".to_string());
    let user_store: Arc<dyn UserStore> = Arc::new(PgUserStore::new(
      clock.clone(),
      database,
      database_secret,
      tracer,
      uuid_generator,
    ));

    TestApi { clock, user_store }
  }

  test_user_store!(
    #[serial]
    || make_test_api().await
  );
}
