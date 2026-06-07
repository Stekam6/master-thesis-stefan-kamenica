use crate::VERSION;
use crate::cmd::CliContext;
use crate::cmd::config::{ConfigArgsRef, populate_system, resolve_config};
use crate::event::{AnyServerEventSink, ServerEvent, StartEvent, Version};
use crate::output::OutFormat;
use ::opentelemetry::logs::LoggerProvider;
use axum::Router;
use clap::Parser;
use eternaltwin_core::types::{DisplayErrorChainExt, WeakError};
use eternaltwin_log::Sink;
use eternaltwin_system::EternaltwinSystem;
use opentelemetry::logs::{LogRecord, Logger};
use std::borrow::Cow;
use std::future::IntoFuture;
use std::io::Stdout;
use std::net::SocketAddr;
use std::path::PathBuf;
use std::str::FromStr;
use std::sync::Arc;
use std::time::Duration;
use tokio::net::TcpListener;
use url::Url;

/// Arguments to the `backend` task.
#[derive(Debug, Parser)]
pub struct Args {
  #[clap(flatten)]
  config: crate::cmd::config::Args,
  #[arg(long, value_enum, default_value_t)]
  format: OutFormat,
  /// Increase server verbosity.
  #[arg(long)]
  verbose: bool,
}

impl ConfigArgsRef for Args {
  fn config_args(&self) -> &crate::cmd::config::Args {
    &self.config
  }
}

pub async fn run(cx: CliContext<'_, Args, Stdout>) -> Result<(), WeakError> {
  let format = cx.args.format;
  let cx = cx.map_out(|out| AnyServerEventSink::new(out, format));

  let exe_path: PathBuf = std::env::current_exe().expect("failed to get current exe path");
  let exe = Url::from_file_path(&exe_path).expect("failed to convert exe path to file url");
  cx.out.send(&ServerEvent::Start(StartEvent {
    version: Version {
      eternaltwin: Cow::Borrowed(VERSION),
    },
    exe,
  }));

  let config = resolve_config(&cx, true).await?;
  let system = EternaltwinSystem::create_dyn(&config, cx.out.into_inner())
    .await
    .map_err(WeakError::wrap)?;

  let backend_logger = system.logger_provider.logger("eternaltwin_cli::backend");

  eprintln!("loaded internal Eternaltwin system");

  populate_system(&system, &config, true).await?;

  eprintln!("initialization complete");

  let mut listen_addr: SocketAddr = match SocketAddr::from_str(&config.backend.listen.value) {
    Ok(addr) => addr,
    Err(e) => {
      eprintln!("invalid listen address {}", &config.backend.listen.value);
      return Err(WeakError::wrap(e));
    }
  };
  if let Some(port) = config.backend.port.value {
    listen_addr.set_port(port);
  }

  let job_rt = {
    let job_rt = Arc::clone(&system.job_runtime);
    async move {
      loop {
        if let Err(e) = job_rt.tick().await {
          eprintln!("job_rt.tick error: {}", e.display_chain());
          eprintln!("job_runtime tick error, sleep for 10min");
          tokio::time::sleep(Duration::from_secs(600)).await;
        }
        if let Err(e) = job_rt.wait_for_available().await {
          eprintln!("job_rt.tick error {}", e.display_chain());
          eprintln!("job_runtime tick error, sleep for 10min");
          tokio::time::sleep(Duration::from_secs(600)).await;
        };
      }
    }
  };

  let listener = TcpListener::bind(listen_addr).await.unwrap();

  let mut log_record = backend_logger.create_log_record();
  log_record.set_timestamp(system.clock.now().into_system());
  log_record.set_event_name("Listen");
  log_record.add_attribute(
    "uri",
    format!("http://localhost:{}/", listener.local_addr().unwrap().port()),
  );
  backend_logger.emit(log_record);

  let app: Router = eternaltwin_rest::app(system);
  let service = app.into_make_service_with_connect_info::<SocketAddr>();
  let server = axum::serve(listener, service).into_future();

  tokio::select! {
    _ = server => {
      panic!("server crash");
    }
    _ = job_rt => {
      panic!("job runtime crash");
    }
  }
}
