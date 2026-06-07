mod dev;
mod opentelemetry;

use ::opentelemetry::trace::TracerProvider;
use eternaltwin_config::{ClockConfig, Config, MailerType, SqliteStoreConfig, StoreConfig};
use eternaltwin_twinoid_store::sqlite::SqliteTwinoidStore;
use std::collections::HashMap;

pub use crate::dev::DevApi;
pub use crate::opentelemetry::backend::OpentelemetryBackendProvider;
use crate::opentelemetry::hyper_client::HyperClient;
use ::opentelemetry::KeyValue;
use eternaltwin_auth_store::mem::MemAuthStore;
use eternaltwin_auth_store::pg::PgAuthStore;
use eternaltwin_auth_store::trace::TraceAuthStore;
use eternaltwin_config::postgres::PostgresConfig;
use eternaltwin_config::sqlite::SqliteConfig;
use eternaltwin_core::api::OwnRef;
use eternaltwin_core::auth::store::AuthStore;
use eternaltwin_core::clock::{Clock, DynScheduler, ErasedScheduler, Scheduler, SystemClock, VirtualClock};
use eternaltwin_core::core::{Instant, SecretString};
use eternaltwin_core::dinoparc::DinoparcStore;
use eternaltwin_core::email::{EmailFormatter, Mailer};
use eternaltwin_core::forum::ForumStore;
use eternaltwin_core::hammerfest::store::HammerfestStore;
use eternaltwin_core::job::{DynJobRuntime, JobRuntime, JobStore, OpaqueTask, OpaqueValue};
use eternaltwin_core::link::store::LinkStore;
use eternaltwin_core::mailer::store::MailerStore;
use eternaltwin_core::oauth::OauthProviderStore;
use eternaltwin_core::opentelemetry::{DynLoggerProvider, DynTracerProvider};
use eternaltwin_core::password::PasswordService;
use eternaltwin_core::shared_write::SharedWrite;
use eternaltwin_core::twinoid::TwinoidStore;
use eternaltwin_core::types::WeakError;
use eternaltwin_core::user::store::UserStore;
use eternaltwin_core::uuid::{Uuid4Generator, UuidGenerator};
use eternaltwin_db_schema::force_create_latest_sqlite;
use eternaltwin_dinoparc_store::mem::MemDinoparcStore;
use eternaltwin_dinoparc_store::pg::{NewPgDinoparcStoreError, PgDinoparcStore};
use eternaltwin_email_formatter::html::HtmlEmailFormatter;
use eternaltwin_email_formatter::json::JsonEmailFormatter;
use eternaltwin_forum_store::mem::MemForumStore;
use eternaltwin_forum_store::pg::PgForumStore;
use eternaltwin_hammerfest_store::mem::MemHammerfestStore;
use eternaltwin_hammerfest_store::pg::{NewPgHammerfestStoreError, PgHammerfestStore};
use eternaltwin_job_store::mem::MemJobStore;
use eternaltwin_job_store::pg::PgJobStore;
use eternaltwin_link_store::mem::MemLinkStore;
use eternaltwin_link_store::pg::PgLinkStore;
use eternaltwin_mailer::client::mock::MemMailer;
use eternaltwin_mailer::client::smtp::{InvalidHeaderNameError, SmtpMailer};
use eternaltwin_mailer::client::trace::TraceMailer;
use eternaltwin_mailer::store::mem::MemMailerStore;
use eternaltwin_mailer::store::pg::PgMailerStore;
use eternaltwin_mailer::store::sqlite::SqliteMailerStore;
use eternaltwin_mailer::store::trace::TraceMailerStore;
use eternaltwin_oauth_client::RfcOauthClient;
use eternaltwin_oauth_provider_store::mem::MemOauthProviderStore;
use eternaltwin_oauth_provider_store::pg::PgOauthProviderStore;
use eternaltwin_oauth_provider_store::trace::TraceOauthProviderStore;
use eternaltwin_password::scrypt::{OsRng, ScryptPasswordService};
use eternaltwin_services::auth::{AuthService, DynAuthService};
use eternaltwin_services::dinoparc::{DinoparcService, DynDinoparcService};
use eternaltwin_services::forum::{DynForumService, ForumService};
use eternaltwin_services::hammerfest::{DynHammerfestService, HammerfestService};
use eternaltwin_services::job::{DynJobRuntimeExtra, DynJobService, JobRuntimeExtra, JobService};
use eternaltwin_services::mailer::send_email::SendEmailWorker;
use eternaltwin_services::mailer::{DynMailerService, MailerService};
use eternaltwin_services::oauth::{DynOauthService, OauthService};
use eternaltwin_services::twinoid::{DynTwinoidService, TwinoidService};
use eternaltwin_services::user::{DynUserService, UserService};
use eternaltwin_twinoid_store::mem::MemTwinoidStore;
use eternaltwin_twinoid_store::pg::PgTwinoidStore;
use eternaltwin_twinoid_store::trace::TraceTwinoidStore;
use eternaltwin_user_store::mem::MemUserStore;
use eternaltwin_user_store::pg::PgUserStore;
use eternaltwin_user_store::trace::TraceUserStore;
use opentelemetry_otlp::{WithExportConfig as _, WithHttpConfig as _, WithTonicConfig as _};
use opentelemetry_sdk::Resource;
use opentelemetry_sdk::logs::BatchLogProcessor;
use opentelemetry_sdk::resource::TelemetryResourceDetector;
use opentelemetry_sdk::trace::BatchSpanProcessor;
use sqlx::postgres::{PgConnectOptions, PgPoolOptions};
use sqlx::sqlite::{SqliteConnectOptions, SqlitePoolOptions};
use sqlx::types::JsonValue;
use sqlx::{PgPool, SqlitePool};
use std::future::Future;
use std::path::PathBuf;
use std::pin::Pin;
use std::str::FromStr;
use std::sync::Arc;
use tonic::metadata::{MetadataKey, MetadataMap};
use url::Url;

/// On-demand and cached pg pool factory
struct LazyPgPool<'a, ConfigMeta> {
  config: &'a PostgresConfig<ConfigMeta>,
  pool: Option<PgPool>,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum GetPgPoolError {
  #[error("missing Postgres database configuration")]
  MissingConfig,
  #[error("failed to connect to the Postgres database")]
  Connect(#[from] WeakError),
}

impl<'a, ConfigMeta> LazyPgPool<'a, ConfigMeta> {
  pub fn new(config: &'a PostgresConfig<ConfigMeta>) -> Self {
    Self { config, pool: None }
  }

  pub async fn get(&mut self) -> Result<PgPool, GetPgPoolError> {
    let pool = match &self.pool {
      Some(pool) => pool,
      None => {
        let pool: PgPool = PgPoolOptions::new()
          .max_connections(self.config.max_connections.value)
          .connect_with(
            PgConnectOptions::new()
              .host(&self.config.host.value)
              .port(self.config.port.value)
              .database(&self.config.name.value)
              .username(&self.config.user.value)
              .password(&self.config.password.value),
          )
          .await
          .map_err(WeakError::wrap)?;

        self.pool.insert(pool)
      }
    };
    Ok(pool.clone())
  }
}

/// On-demand and cached sqlite pool factory
struct LazySqlitePool<'a, ConfigMeta> {
  config: &'a SqliteConfig<ConfigMeta>,
  pool: Option<SqlitePool>,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum GetSqlitePoolError {
  #[error("missing Sqlite database configuration")]
  MissingConfig,
  #[error("failed to resolve Sqlite database file: {1:?}")]
  ResolveFile(#[source] WeakError, String),
  #[error("failed to check if Sqlite database file already exists: {1:?}")]
  CheckExists(#[source] WeakError, PathBuf),
  #[error("failed to connect to the Sqlite database: {1:?}")]
  Connect(#[source] WeakError, PathBuf),
  #[error("failed to reset Sqlite database state")]
  Reset(#[source] WeakError),
}

impl<'a, ConfigMeta> LazySqlitePool<'a, ConfigMeta> {
  pub fn new(config: &'a SqliteConfig<ConfigMeta>) -> Self {
    Self { config, pool: None }
  }

  pub async fn get(&mut self) -> Result<SqlitePool, GetSqlitePoolError> {
    let pool = match &self.pool {
      Some(pool) => pool,
      None => {
        let abs_file_path = {
          let file_path = self.config.file.value.as_str();
          if file_path.starts_with("./") || file_path.starts_with("../") {
            std::env::current_dir()
              .map_err(|_| {
                GetSqlitePoolError::ResolveFile(
                  WeakError::new("failed to read current working directory"),
                  String::from(file_path),
                )
              })?
              .join(file_path)
          } else {
            Url::parse(file_path)
              .map_err(|_| {
                GetSqlitePoolError::ResolveFile(
                  WeakError::new("sqlite file must be relative or a valid URL"),
                  String::from(file_path),
                )
              })?
              .to_file_path()
              .map_err(|_| {
                GetSqlitePoolError::ResolveFile(
                  WeakError::new("sqlite file must be relative or a valid `file:` URL"),
                  String::from(file_path),
                )
              })?
          }
        };

        let needs_reset: bool = match std::fs::File::create(abs_file_path.as_path()) {
          Ok(f) => {
            drop(f);
            true
          }
          Err(e) if e.kind() == std::io::ErrorKind::NotFound => false,
          Err(e) => {
            return Err(GetSqlitePoolError::CheckExists(
              WeakError::wrap(e),
              abs_file_path.clone(),
            ));
          }
        };

        let pool = SqlitePoolOptions::new()
          .max_connections(self.config.max_connections.value)
          .connect_with(SqliteConnectOptions::new().filename(abs_file_path.as_path()))
          .await
          .map_err(|e| GetSqlitePoolError::Connect(WeakError::wrap(e), abs_file_path.clone()))?;

        if needs_reset {
          force_create_latest_sqlite(&pool)
            .await
            .map_err(GetSqlitePoolError::Reset)?;
        }

        self.pool.insert(pool)
      }
    };
    Ok(pool.clone())
  }
}

#[derive(Clone)]
pub struct EternaltwinSystem {
  pub dev: DevApi,
  pub auth: Arc<DynAuthService>,
  pub clock: Arc<dyn Scheduler<Timer = Pin<Box<dyn Future<Output = ()> + Send>>>>,
  pub dinoparc: Arc<DynDinoparcService>,
  pub forum: Arc<DynForumService>,
  pub hammerfest: Arc<DynHammerfestService>,
  pub job: Arc<DynJobService>,
  pub job_runtime: Arc<DynJobRuntime<'static, DynJobRuntimeExtra>>,
  pub mailer: Arc<DynMailerService>,
  pub oauth: Arc<DynOauthService>,
  pub twinoid: Arc<DynTwinoidService>,
  pub user: Arc<DynUserService>,
  /// OTLP proxy backend
  pub opentelemetry_backend: OpentelemetryBackendProvider,
  /// Opentelemetry logger provider
  ///
  /// The attached exporters are closed when this value is dropped.
  #[allow(unused)] // present to prevent the inner from being dropped
  pub logger_provider: DynLoggerProvider,
  /// Opentelemetry tracer provider
  ///
  /// It is already passed to service, but it may be used for tracing at
  /// higher levels such as the REST interface.
  ///
  /// The attached exporters are closed when this value is dropped.
  #[allow(unused)] // present to prevent the inner from being dropped
  pub tracer_provider: DynTracerProvider,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
#[allow(clippy::enum_variant_names)]
pub enum CreateSystemError {
  #[error("failed to acquire Postgres database pool")]
  PgPool(#[from] GetPgPoolError),
  #[error("failed to acquire Sqlite database pool")]
  SqlitePool(#[from] GetSqlitePoolError),
  #[error("missing backend.secret")]
  MissingBackendSecret,
  #[error("unknown Opentelemetry exporter type {0:?}")]
  UnknownExporterType(String),
  #[error("failed to build smtp client")]
  SmtpBuilder(#[from] InvalidHeaderNameError),
  #[error("failed to create PgDinoparcStore")]
  PgDinoparcStore(#[source] NewPgDinoparcStoreError),
  #[error("failed to create PgHammerfestStore")]
  PgHammerfestStore(#[source] NewPgHammerfestStoreError),
  #[error("failed to create PgTwinoidStore")]
  PgTwinoidStore(#[source] WeakError),
  #[error("failed to create SqliteTwinoidStore")]
  SqliteTwinoidStore(#[source] WeakError),
}

impl EternaltwinSystem {
  pub async fn create_dyn<ConfigMeta, TyStdout>(
    config: &Config<ConfigMeta>,
    stdout: TyStdout,
  ) -> Result<Self, CreateSystemError>
  where
    TyStdout: SharedWrite + 'static,
  {
    // TODO: Seeded RNG (use clock + seed)
    let uuid_generator: Arc<dyn UuidGenerator> = Arc::new(Uuid4Generator);

    let opentelemetry_backend: OpentelemetryBackendProvider;
    let (logger_provider, tracer_provider): (DynLoggerProvider, DynTracerProvider) =
      if config.opentelemetry.enabled.value {
        let system_resource = Resource::builder()
          .with_attributes(
            config
              .opentelemetry
              .attributes
              .value
              .iter()
              .map(|(k, v)| KeyValue::new(k.clone(), v.value.clone())),
          )
          .with_detector(Box::new(TelemetryResourceDetector))
          .build();

        let mut logger_provider_builder =
          opentelemetry_sdk::logs::SdkLoggerProvider::builder().with_resource(system_resource.clone());

        let mut tracer_provider_builder = opentelemetry_sdk::trace::SdkTracerProvider::builder()
          .with_id_generator(opentelemetry::IdGenerator::new(Arc::clone(&uuid_generator)))
          .with_resource(system_resource);

        let stdout: Arc<dyn SharedWrite> = Arc::new(stdout);
        for exporter_config in config.opentelemetry.exporter.value.values() {
          let (log_processor, span_processor): (_, _) = match exporter_config.r#type.value.as_str() {
            "Grpc" => {
              let mut metadata = MetadataMap::with_capacity(exporter_config.metadata.value.len());
              for (key, value) in &exporter_config.metadata.value {
                metadata.insert(
                  MetadataKey::from_str(key).expect("invalid metadata key"),
                  value.value.parse().expect("invalid metadata value"),
                );
              }
              let exporter = opentelemetry_otlp::LogExporter::builder()
                .with_tonic()
                .with_endpoint(exporter_config.endpoint.value.as_str())
                .with_timeout(exporter_config.timeout.value.into_std())
                .with_metadata(metadata.clone())
                .build()
                .expect("grpc log exporter is valid");
              let log_processor = BatchLogProcessor::builder(exporter).build();
              let exporter = opentelemetry_otlp::SpanExporter::builder()
                .with_tonic()
                .with_endpoint(exporter_config.endpoint.value.as_str())
                .with_timeout(exporter_config.timeout.value.into_std())
                .with_metadata(metadata)
                .build()
                .expect("grpc span exporter is valid");
              let span_processor = BatchSpanProcessor::builder(exporter).build();
              (log_processor, span_processor)
            }
            "HttpJson" => {
              let headers = exporter_config
                .metadata
                .value
                .iter()
                .map(|(key, value)| (key.clone(), value.value.clone()))
                .collect::<HashMap<String, String>>();
              let exporter = opentelemetry_otlp::LogExporter::builder()
                .with_http()
                .with_endpoint(exporter_config.endpoint.value.as_str())
                .with_timeout(exporter_config.timeout.value.into_std())
                .with_http_client(HyperClient::default())
                .with_headers(headers.clone())
                .build()
                .expect("http log exporter is valid");
              let log_processor = BatchLogProcessor::builder(exporter).build();
              let exporter = opentelemetry_otlp::SpanExporter::builder()
                .with_http()
                .with_endpoint(exporter_config.endpoint.value.as_str())
                .with_timeout(exporter_config.timeout.value.into_std())
                .with_http_client(HyperClient::default())
                .with_headers(headers)
                .build()
                .expect("http span exporter is valid");
              let span_processor = BatchSpanProcessor::builder(exporter).build();
              (log_processor, span_processor)
            }
            "Human" => {
              let exporter = crate::opentelemetry::human::new_exporter(Arc::clone(&stdout));
              let log_processor = BatchLogProcessor::builder(exporter).build();
              let exporter = crate::opentelemetry::human::new_exporter(Arc::clone(&stdout));
              let span_processor = BatchSpanProcessor::builder(exporter).build();
              (log_processor, span_processor)
            }
            "Jsonl" => {
              let exporter = crate::opentelemetry::jsonl::new_exporter(Arc::clone(&stdout));
              let log_processor = BatchLogProcessor::builder(exporter).build();
              let exporter = crate::opentelemetry::jsonl::new_exporter(Arc::clone(&stdout));
              let span_processor = BatchSpanProcessor::builder(exporter).build();
              (log_processor, span_processor)
            }
            ty => return Err(CreateSystemError::UnknownExporterType(ty.to_string())),
          };
          logger_provider_builder = logger_provider_builder.with_log_processor(log_processor);
          tracer_provider_builder = tracer_provider_builder.with_span_processor(span_processor);
        }
        opentelemetry_backend = OpentelemetryBackendProvider::from_config(&config.opentelemetry.exporter.value, stdout);
        let logger_provider = logger_provider_builder.build();
        let tracer_provider = tracer_provider_builder.build();
        (
          DynLoggerProvider::regular(logger_provider),
          DynTracerProvider::regular(tracer_provider),
        )
      } else {
        opentelemetry_backend = OpentelemetryBackendProvider::empty();
        (DynLoggerProvider::noop(), DynTracerProvider::noop())
      };

    let dev = DevApi::new();
    let (clock, scheduler): (Arc<dyn Clock>, Arc<DynScheduler>) = match config.backend.clock.value {
      ClockConfig::System => {
        let clock = Arc::new(ErasedScheduler::new(SystemClock));
        let scheduler = Arc::clone(&clock);
        (clock, scheduler)
      }
      ClockConfig::Virtual => {
        let clock = Arc::new(ErasedScheduler::new(VirtualClock::new(Instant::ymd_hms(
          2020, 1, 1, 0, 0, 0,
        ))));
        let scheduler = Arc::clone(&clock);
        (clock, scheduler)
      }
    };
    let mut db = LazyPgPool::new(&config.postgres);
    let mut sqlite = LazySqlitePool::new(&config.sqlite);
    let secret_str = match config.backend.secret.value.as_ref() {
      Some(secret) => SecretString::new(secret.to_string()),
      None => return Err(CreateSystemError::MissingBackendSecret),
    };
    let secret_bytes = secret_str.as_str().as_bytes().to_vec();

    let rng = OsRng;

    let email_formatter: Arc<dyn EmailFormatter> = match config.backend.mailer.value {
      MailerType::Mock => Arc::new(JsonEmailFormatter),
      MailerType::Network => Arc::new(HtmlEmailFormatter),
    };
    let mailer: Arc<dyn Mailer> = match config.backend.mailer.value {
      MailerType::Mock => Arc::new(TraceMailer::new(
        Arc::clone(&clock),
        MemMailer::new(true),
        tracer_provider.tracer("eternaltwin_mailer::client::mock"),
      )),
      MailerType::Network => Arc::new({
        let mut mailer = SmtpMailer::builder(
          config.mailer.host.value.clone(),
          config.mailer.username.value.clone(),
          config.mailer.password.value.clone(),
          config.mailer.sender.value.clone(),
        );
        for header in config.mailer.headers.value.iter() {
          mailer.ascii_header(&header.name, header.value.clone())?;
        }
        TraceMailer::new(
          Arc::clone(&clock),
          mailer.build(),
          tracer_provider.tracer("eternaltwin_mailer::client::smtp"),
        )
      }),
    };
    let password: Arc<dyn PasswordService> = Arc::new(ScryptPasswordService::new(
      rng,
      config.scrypt.max_time.value,
      config.scrypt.max_mem_frac.value,
    ));

    let auth_store: Arc<dyn AuthStore> = match config.backend.auth_store.value {
      StoreConfig::Postgres => Arc::new(TraceAuthStore::new(
        Arc::clone(&clock),
        tracer_provider.tracer("eternaltwin_auth_store::pg"),
        PgAuthStore::new(
          Arc::clone(&clock),
          OwnRef(db.get().await?),
          Arc::clone(&uuid_generator),
          secret_str.clone(),
        ),
      )),
      StoreConfig::Memory => Arc::new(TraceAuthStore::new(
        Arc::clone(&clock),
        tracer_provider.tracer("eternaltwin_auth_store::mem"),
        MemAuthStore::new(Arc::clone(&clock), Arc::clone(&uuid_generator)),
      )),
    };

    let dinoparc_store: Arc<dyn DinoparcStore> = match config.backend.dinoparc_store.value {
      StoreConfig::Postgres => Arc::new(
        PgDinoparcStore::new(Arc::clone(&clock), OwnRef(db.get().await?), Arc::clone(&uuid_generator))
          .await
          .map_err(CreateSystemError::PgDinoparcStore)?,
      ),
      StoreConfig::Memory => Arc::new(MemDinoparcStore::new(Arc::clone(&clock))),
    };
    let forum_store: Arc<dyn ForumStore> = match config.backend.forum_store.value {
      StoreConfig::Postgres => Arc::new(PgForumStore::new(
        Arc::clone(&clock),
        OwnRef(db.get().await?),
        Arc::clone(&uuid_generator),
      )),
      StoreConfig::Memory => Arc::new(MemForumStore::new(Arc::clone(&clock), Arc::clone(&uuid_generator))),
    };
    let hammerfest_store: Arc<dyn HammerfestStore> = match config.backend.hammerfest_store.value {
      StoreConfig::Postgres => Arc::new(
        PgHammerfestStore::new(
          Arc::clone(&clock),
          OwnRef(db.get().await?),
          secret_str.clone(),
          Arc::clone(&uuid_generator),
        )
        .await
        .map_err(CreateSystemError::PgHammerfestStore)?,
      ),
      StoreConfig::Memory => Arc::new(MemHammerfestStore::new(Arc::clone(&clock))),
    };
    let job_store: Arc<dyn JobStore<OpaqueTask, OpaqueValue>> = match config.backend.job_store.value {
      StoreConfig::Postgres => Arc::new(PgJobStore::new(
        OwnRef(db.get().await?),
        secret_str.clone(),
        Arc::clone(&uuid_generator),
      )),
      StoreConfig::Memory => Arc::new(MemJobStore::new(Arc::clone(&uuid_generator))),
    };
    let link_store: Arc<dyn LinkStore> = match config.backend.link_store.value {
      StoreConfig::Postgres => Arc::new(PgLinkStore::new(Arc::clone(&clock), OwnRef(db.get().await?))),
      StoreConfig::Memory => Arc::new(MemLinkStore::new(Arc::clone(&clock))),
    };
    let mailer_store: Arc<dyn MailerStore<JsonValue>> = match config.backend.mailer_store.value {
      SqliteStoreConfig::Memory => Arc::new(TraceMailerStore::new(
        Arc::clone(&clock),
        MemMailerStore::new(Arc::clone(&uuid_generator)).await,
        tracer_provider.tracer("eternaltwin_mailer::store::mem"),
      )),
      SqliteStoreConfig::Postgres => Arc::new(TraceMailerStore::new(
        Arc::clone(&clock),
        PgMailerStore::new(OwnRef(db.get().await?), secret_str.clone(), Arc::clone(&uuid_generator)),
        tracer_provider.tracer("eternaltwin_mailer::store::pg"),
      )),
      SqliteStoreConfig::Sqlite => Arc::new(TraceMailerStore::new(
        Arc::clone(&clock),
        SqliteMailerStore::new(OwnRef(sqlite.get().await?), Arc::clone(&uuid_generator)),
        tracer_provider.tracer("eternaltwin_mailer::store::mem"),
      )),
    };
    let oauth_provider_store: Arc<dyn OauthProviderStore> = match config.backend.oauth_provider_store.value {
      StoreConfig::Postgres => Arc::new(TraceOauthProviderStore::new(
        Arc::clone(&clock),
        PgOauthProviderStore::new(
          Arc::clone(&clock),
          OwnRef(db.get().await?),
          Arc::clone(&password),
          Arc::clone(&uuid_generator),
          secret_str.clone(),
        ),
        tracer_provider.tracer("eternaltwin_oauth_provider_store::pg"),
      )),
      StoreConfig::Memory => Arc::new(TraceOauthProviderStore::new(
        Arc::clone(&clock),
        MemOauthProviderStore::new(Arc::clone(&clock), Arc::clone(&password), Arc::clone(&uuid_generator)),
        tracer_provider.tracer("eternaltwin_oauth_provider_store::mem"),
      )),
    };
    let user_store: Arc<dyn UserStore> = match config.backend.user_store.value {
      StoreConfig::Postgres => Arc::new(TraceUserStore::new(
        Arc::clone(&clock),
        tracer_provider.tracer("eternaltwin_user_store::pg"),
        PgUserStore::new(
          Arc::clone(&clock),
          OwnRef(db.get().await?),
          secret_str.clone(),
          tracer_provider.tracer("eternaltwin_user_store::pg"),
          Arc::clone(&uuid_generator),
        ),
      )),
      StoreConfig::Memory => Arc::new(TraceUserStore::new(
        Arc::clone(&clock),
        tracer_provider.tracer("eternaltwin_user_store::mem"),
        MemUserStore::new(Arc::clone(&clock), Arc::clone(&uuid_generator)),
      )),
    };
    let twinoid_store: Arc<dyn TwinoidStore> = match config.backend.twinoid_store.value {
      SqliteStoreConfig::Memory => Arc::new(TraceTwinoidStore::new(
        Arc::clone(&clock),
        tracer_provider.tracer("eternaltwin_twinoid_store::mem"),
        MemTwinoidStore::new(Arc::clone(&clock), Arc::clone(&uuid_generator)).await,
      )),
      SqliteStoreConfig::Postgres => Arc::new(TraceTwinoidStore::new(
        Arc::clone(&clock),
        tracer_provider.tracer("eternaltwin_twinoid_store::pg"),
        PgTwinoidStore::new(
          Arc::clone(&clock),
          OwnRef(db.get().await?),
          secret_str.clone(),
          Arc::clone(&uuid_generator),
        )
        .await
        .map_err(CreateSystemError::PgTwinoidStore)?,
      )),
      SqliteStoreConfig::Sqlite => Arc::new(TraceTwinoidStore::new(
        Arc::clone(&clock),
        tracer_provider.tracer("eternaltwin_twinoid_store::sqlite"),
        SqliteTwinoidStore::new(
          Arc::clone(&clock),
          OwnRef(sqlite.get().await?),
          Arc::clone(&uuid_generator),
        )
        .await
        .map_err(CreateSystemError::SqliteTwinoidStore)?,
      )),
    };

    let auth = Arc::new(AuthService::new(
      Arc::clone(&auth_store),
      Arc::clone(&clock),
      Arc::clone(&dinoparc_store),
      Arc::clone(&email_formatter),
      Arc::clone(&hammerfest_store),
      Arc::clone(&link_store),
      Arc::clone(&mailer),
      Arc::clone(&oauth_provider_store),
      Arc::clone(&password),
      Arc::clone(&user_store),
      tracer_provider.tracer("eternaltwin_services::auth"),
      Arc::clone(&twinoid_store),
      Arc::clone(&uuid_generator),
      secret_bytes.clone(),
      secret_bytes,
    ));

    let dinoparc = Arc::new(DinoparcService::new(
      Arc::clone(&dinoparc_store),
      Arc::clone(&link_store),
      Arc::clone(&user_store),
    ));

    let forum = Arc::new(ForumService::new(
      Arc::clone(&clock),
      Arc::clone(&forum_store),
      Arc::clone(&user_store),
    ));

    let hammerfest = Arc::new(HammerfestService::new(
      Arc::clone(&hammerfest_store),
      Arc::clone(&link_store),
      Arc::clone(&user_store),
    ));

    let oauth = Arc::new(OauthService::new(
      Arc::clone(&oauth_provider_store),
      Arc::clone(&user_store),
    ));

    let twinoid = Arc::new(TwinoidService::new(
      Arc::clone(&clock),
      Arc::clone(&link_store),
      Arc::clone(&twinoid_store),
      Arc::clone(&user_store),
    ));

    let user = Arc::new(UserService::new(
      Arc::clone(&auth_store),
      Arc::clone(&clock),
      Arc::clone(&dinoparc_store),
      Arc::clone(&hammerfest_store),
      Arc::clone(&link_store),
      password,
      Arc::clone(&twinoid_store),
      Arc::clone(&user_store),
    ));

    let mut job_runtime = JobRuntime::new(
      Arc::clone(&scheduler),
      Arc::clone(&job_store),
      tracer_provider.tracer("eternaltwin_core::job"),
      JobRuntimeExtra {
        hammerfest_store: Arc::clone(&hammerfest_store),
        mailer_client: Arc::clone(&mailer),
        mailer_store: Arc::clone(&mailer_store),
        twinoid_store: Arc::clone(&twinoid_store),
      },
    );
    // job_runtime.register::<ArchiveTwinoidUsers>();
    // job_runtime.register::<ScrapeAllHammerfestProfiles>();
    // job_runtime.register::<ScrapeHammerfestThread>();
    // job_runtime.register::<ScrapeHammerfestThreadList>();
    job_runtime.register::<SendEmailWorker>();
    let job_runtime = Arc::new(job_runtime);

    let mailer = Arc::new(MailerService::new(
      Arc::clone(&scheduler),
      Arc::clone(&job_runtime),
      Arc::clone(&mailer_store),
      Arc::clone(&user_store),
    ));

    let job = Arc::new(JobService::new(
      Arc::clone(&scheduler),
      Arc::clone(&job_runtime),
      Arc::clone(&job_store),
      Arc::clone(&user_store),
    ));

    Ok(EternaltwinSystem {
      dev,
      auth,
      clock: scheduler,
      dinoparc,
      forum,
      hammerfest,
      job,
      job_runtime,
      mailer,
      oauth,
      twinoid,
      user,
      logger_provider,
      tracer_provider,
      opentelemetry_backend,
    })
  }
}

#[derive(Clone)]
pub struct ExtendedEternaltwinSystem {
  pub base: EternaltwinSystem,
  pub twinoid_oauth_client: Arc<dyn RfcOauthClient>,
}
