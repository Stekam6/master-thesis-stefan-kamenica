use async_trait::async_trait;
use eternaltwin_core::api::SyncRef;
use eternaltwin_core::auth::SessionId;
use eternaltwin_core::auth::store::RawSession;
use eternaltwin_core::auth::store::create_session::CreateSession;
use eternaltwin_core::auth::store::create_validated_email_verification::CreateValidatedEmailVerification;
use eternaltwin_core::auth::store::delete_all_sessions::DeleteAllSessions;
use eternaltwin_core::auth::store::get_and_touch_session::GetAndTouchSession;
use eternaltwin_core::clock::{Clock, ClockRef};
use eternaltwin_core::core::{FinitePeriod, Handler, Instant, PeriodLower, SecretString};
use eternaltwin_core::types::WeakError;
use eternaltwin_core::user::UserId;
use eternaltwin_core::uuid::{UuidGenerator, UuidGeneratorRef};
use sqlx::PgPool;
use std::net::Ipv6Addr;
use std::str::FromStr;

pub struct PgAuthStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyUuidGenerator: UuidGeneratorRef,
{
  clock: TyClock,
  database: TyDatabase,
  uuid_generator: TyUuidGenerator,
  #[allow(unused)]
  database_secret: SecretString,
}

impl<TyClock, TyDatabase, TyUuidGenerator> PgAuthStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyUuidGenerator: UuidGeneratorRef,
{
  pub fn new(
    clock: TyClock,
    database: TyDatabase,
    uuid_generator: TyUuidGenerator,
    database_secret: SecretString,
  ) -> Self {
    Self {
      clock,
      database,
      uuid_generator,
      database_secret,
    }
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<CreateValidatedEmailVerification>
  for PgAuthStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, _cmd: CreateValidatedEmailVerification) -> Result<(), WeakError> {
    eprintln!("Warning: PgAuthStore#create_validated_email_verification is a no-op stub");
    Ok(())
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<CreateSession> for PgAuthStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: CreateSession) -> Result<RawSession, WeakError> {
    let session_id = SessionId::from_uuid(self.uuid_generator.uuid_generator().next());
    let now = cmd.now;

    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      period: FinitePeriod,
    }

    let row: Row = sqlx::query_as::<_, Row>(
      r"
          INSERT INTO sessions(
            session_id, user_id, period, creation_ip, ctime, atime, data
          )
          VALUES (
            $1::SESSION_ID, $2::USER_ID, $3::period_lower, $4::inet, $5::INSTANT, $5::INSTANT, '{}'
          )
          RETURNING period;
          ",
    )
    .bind(session_id)
    .bind(cmd.user.id)
    .bind(PeriodLower::new(now, Some(now + cmd.duration)))
    .bind(cmd.ip.map(|ip| ip.to_string()))
    .bind(now)
    .fetch_one(&*self.database)
    .await
    .map_err(WeakError::wrap)?;
    Ok(RawSession {
      id: session_id,
      user: cmd.user,
      period: row.period,
      creation_ip: cmd.ip,
      atime: row.period.start,
    })
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<GetAndTouchSession>
  for PgAuthStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: GetAndTouchSession) -> Result<Option<RawSession>, WeakError> {
    let now = self.clock.clock().now();

    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      period: FinitePeriod,
      creation_ip: Option<String>,
      atime: Instant,
      user_id: UserId,
    }

    // language=PostgreSQL
    let row = sqlx::query_as::<_, Row>(
      r"
      UPDATE sessions
      SET atime = $2::INSTANT
      WHERE session_id = $1::SESSION_ID
      RETURNING sessions.period, host(sessions.creation_ip)::text as creation_ip, sessions.atime, sessions.user_id;
      ",
    )
    .bind(cmd.session)
    .bind(now)
    .fetch_optional(&*self.database)
    .await
    .map_err(WeakError::wrap)?;

    Ok(if let Some(row) = row {
      Some(RawSession {
        id: cmd.session,
        user: row.user_id.into(),
        period: row.period,
        creation_ip: row
          .creation_ip
          .as_deref()
          .map(Ipv6Addr::from_str)
          .transpose()
          .map_err(WeakError::wrap)?,
        atime: row.atime,
      })
    } else {
      None
    })
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<DeleteAllSessions>
  for PgAuthStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<PgPool>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: DeleteAllSessions) -> Result<(), WeakError> {
    // language=PostgreSQL
    let _result = sqlx::query(
      r"
      DELETE FROM sessions
      WHERE user_id = $1::USER_ID
      ",
    )
    .bind(cmd.user.id)
    .execute(&*self.database)
    .await
    .map_err(WeakError::wrap)?;

    Ok(())
  }
}

#[cfg(test)]
mod test {
  use super::PgAuthStore;
  use crate::test::TestApi;
  use eternaltwin_core::auth::store::AuthStore;
  use eternaltwin_core::clock::VirtualClock;
  use eternaltwin_core::core::{Instant, SecretString};
  use eternaltwin_core::user::store::UserStore;
  use eternaltwin_core::uuid::Uuid4Generator;
  use eternaltwin_db_schema::force_create_latest;
  use eternaltwin_user_store::pg::PgUserStore;
  use opentelemetry::trace::TracerProvider;
  use opentelemetry::trace::noop::NoopTracerProvider;
  use serial_test::serial;
  use sqlx::PgPool;
  use sqlx::postgres::{PgConnectOptions, PgPoolOptions};
  use std::sync::Arc;

  async fn make_test_api() -> TestApi<Arc<dyn AuthStore>, Arc<VirtualClock>, Arc<dyn UserStore>> {
    let config = eternaltwin_config::Config::for_test();
    let tracer_provider = NoopTracerProvider::new();
    let tracer = tracer_provider.tracer("auth_store_test");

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
    let database_secret = SecretString::new("dev_secret".to_string());
    let uuid_generator = Arc::new(Uuid4Generator);
    let auth_store: Arc<dyn AuthStore> = Arc::new(PgAuthStore::new(
      Arc::clone(&clock),
      Arc::clone(&database),
      uuid_generator,
      database_secret.clone(),
    ));

    let user_store: Arc<dyn UserStore> = Arc::new(PgUserStore::new(
      Arc::clone(&clock),
      Arc::clone(&database),
      database_secret,
      tracer,
      Uuid4Generator,
    ));

    TestApi {
      auth_store,
      clock,
      user_store,
    }
  }

  test_dinoparc_store!(
    #[serial]
    || make_test_api().await
  );
}
