use crate::cmd::CliContext;
use crate::cmd::config::{ConfigArgsRef, resolve_config};
use crate::event::AnyServerEventSink;
use crate::output::OutFormat;
use clap::Parser;
use eternaltwin_core::types::WeakError;
use eternaltwin_db_schema::SchemaStateRef;
use sqlx::PgPool;
use sqlx::postgres::{PgConnectOptions, PgPoolOptions};

#[derive(Debug, Parser)]
pub struct Args {
  #[clap(flatten)]
  config: crate::cmd::config::Args,
}

impl ConfigArgsRef for Args {
  fn config_args(&self) -> &crate::cmd::config::Args {
    &self.config
  }
}

pub async fn run(cx: CliContext<'_, Args>) -> Result<(), WeakError> {
  let cx = cx.map_out(|out| AnyServerEventSink::new(out, OutFormat::Text));
  let config = resolve_config(&cx, false).await?;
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
  eprintln!("Starting check");
  let state: SchemaStateRef<'_> = eternaltwin_db_schema::get_state(&admin_database).await.unwrap();
  eprintln!("State: {:#?}", state.state());
  eprintln!("Check complete");
  admin_database.close().await;
  Ok(())
}
