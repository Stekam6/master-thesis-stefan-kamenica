use crate::opentelemetry::LogData;
use crate::opentelemetry::human::new_exporter as human_exporter;
use crate::opentelemetry::hyper_client::HyperClient;
use crate::opentelemetry::jsonl::new_exporter as jsonl_exporter;
use crate::opentelemetry::local::LocalOtelExporter;
use eternaltwin_config::opentelemetry::exporter::ExporterConfig;
use eternaltwin_core::shared_write::SharedWrite;
use eternaltwin_core::types::DisplayErrorChain;
use opentelemetry::logs::Severity;
use opentelemetry_otlp::{WithExportConfig as _, WithHttpConfig as _, WithTonicConfig as _};
use opentelemetry_sdk::Resource;
use opentelemetry_sdk::error::OTelSdkResult;
use opentelemetry_sdk::logs::{LogBatch, LogExporter};
use opentelemetry_sdk::trace::{SpanData, SpanExporter};
use std::collections::{BTreeMap, HashMap};
use std::str::FromStr;
use std::sync::Arc;
use std::time::Duration;
use tonic::metadata::{MetadataKey, MetadataMap};

#[derive(Clone)]
pub struct OpentelemetryBackendProvider {
  config: BTreeMap<String, ExporterConfig<()>>,
  stdout: Arc<dyn SharedWrite>,
}

impl OpentelemetryBackendProvider {
  pub(crate) fn from_config<TyMeta>(
    config: &BTreeMap<String, ExporterConfig<TyMeta>>,
    stdout: Arc<dyn SharedWrite>,
  ) -> Self {
    Self {
      config: config
        .iter()
        .map(|(k, v)| (k.clone(), v.clone_without_meta()))
        .collect(),
      stdout,
    }
  }

  pub fn empty() -> Self {
    Self {
      config: BTreeMap::new(),
      stdout: Arc::new(std::io::sink()),
    }
  }

  fn metadata_to_tonic<M>(config: &ExporterConfig<M>) -> MetadataMap {
    let mut metadata = MetadataMap::with_capacity(config.metadata.value.len());
    for (key, value) in &config.metadata.value {
      metadata.insert(
        MetadataKey::from_str(key).expect("invalid metadata key"),
        value.value.parse().expect("invalid metadata value"),
      );
    }
    metadata
  }

  fn metadata_to_http_headers<M>(config: &ExporterConfig<M>) -> HashMap<String, String> {
    config
      .metadata
      .value
      .iter()
      .map(|(key, value)| (key.clone(), value.value.clone()))
      .collect()
  }

  /// instantiate fresh span exporters
  fn span_exporters(&self) -> Vec<OtelSpanExporter> {
    self
      .config
      .values()
      .map(|exporter_config| match exporter_config.r#type.value.as_str() {
        "Grpc" => OtelSpanExporter(SpanExporterKind::Otlp(
          opentelemetry_otlp::SpanExporter::builder()
            .with_tonic()
            .with_endpoint(exporter_config.endpoint.value.as_str())
            .with_timeout(exporter_config.timeout.value.into_std())
            .with_metadata(Self::metadata_to_tonic(exporter_config))
            .build()
            .expect("grpc span exporter is valid"),
        )),
        "HttpJson" => OtelSpanExporter(SpanExporterKind::Otlp(
          opentelemetry_otlp::SpanExporter::builder()
            .with_http()
            .with_endpoint(exporter_config.endpoint.value.as_str())
            .with_timeout(exporter_config.timeout.value.into_std())
            .with_http_client(HyperClient::default())
            .with_headers(Self::metadata_to_http_headers(exporter_config))
            .build()
            .expect("http span exporter is valid"),
        )),
        "Human" => OtelSpanExporter(SpanExporterKind::Local(human_exporter(Arc::clone(&self.stdout)))),
        "Jsonl" => OtelSpanExporter(SpanExporterKind::Local(jsonl_exporter(Arc::clone(&self.stdout)))),
        ty => unimplemented!("exporter type {ty:?}"),
      })
      .collect()
  }

  /// instantiate fresh log exporters
  fn log_exporters(&self) -> Vec<OtelLogExporter> {
    self
      .config
      .values()
      .map(|exporter_config| match exporter_config.r#type.value.as_str() {
        "Grpc" => OtelLogExporter(LogExporterKind::Otlp(
          opentelemetry_otlp::LogExporter::builder()
            .with_tonic()
            .with_endpoint(exporter_config.endpoint.value.as_str())
            .with_timeout(exporter_config.timeout.value.into_std())
            .with_metadata(Self::metadata_to_tonic(exporter_config))
            .build()
            .expect("grpc log exporter is valid"),
        )),
        "HttpJson" => OtelLogExporter(LogExporterKind::Otlp(
          opentelemetry_otlp::LogExporter::builder()
            .with_http()
            .with_endpoint(exporter_config.endpoint.value.as_str())
            .with_timeout(exporter_config.timeout.value.into_std())
            .with_http_client(HyperClient::default())
            .with_headers(Self::metadata_to_http_headers(exporter_config))
            .build()
            .expect("http log exporter is valid"),
        )),
        "Human" => OtelLogExporter(LogExporterKind::Local(human_exporter(Arc::clone(&self.stdout)))),
        "Jsonl" => OtelLogExporter(LogExporterKind::Local(jsonl_exporter(Arc::clone(&self.stdout)))),
        ty => unimplemented!("exporter type {ty:?}"),
      })
      .collect()
  }

  /// Checks if no exporter is active
  ///
  /// If this function returns `true` then `Self::write_span_batch` and
  /// `Self::write_log_batch` are no-ops. This allows a check to bail
  /// out of telemetry earlier.
  pub fn is_empty(&self) -> bool {
    self.config.is_empty()
  }

  pub async fn write_span_batch(&self, resource: &Resource, spans: &[SpanData]) {
    if spans.is_empty() {
      return;
    }

    for mut exporter in self.span_exporters() {
      exporter.set_resource(resource);
      let res = exporter
        .export(Vec::from(spans))
        .await
        .and_then(|_| exporter.shutdown());
      if let Err(e) = res {
        eprintln!("error exporting traces: {}", DisplayErrorChain(&e));
      }
    }
  }

  pub async fn write_log_batch(&self, resource: &Resource, logs: &[LogData]) {
    if logs.is_empty() {
      return;
    }

    let batch: Vec<_> = logs.iter().map(|(record, instr)| (record, instr)).collect();
    for mut exporter in self.log_exporters() {
      exporter.set_resource(resource);
      let res = exporter
        .export(LogBatch::new(&batch))
        .await
        .and_then(|_| exporter.shutdown());
      if let Err(e) = res {
        eprintln!("error exporting logs: {}", DisplayErrorChain(&e));
      }
    }
  }
}

#[derive(Debug)]
pub struct OtelLogExporter(LogExporterKind);

// `LogExporter` isn't object-safe, so this implements manual dispatch.
#[expect(clippy::large_enum_variant)]
#[derive(Debug)]
enum LogExporterKind {
  Otlp(opentelemetry_otlp::LogExporter),
  Local(LocalOtelExporter),
}

impl LogExporter for OtelLogExporter {
  async fn export(&self, batch: LogBatch<'_>) -> OTelSdkResult {
    match &self.0 {
      LogExporterKind::Otlp(e) => LogExporter::export(e, batch).await,
      LogExporterKind::Local(e) => LogExporter::export(e, batch).await,
    }
  }

  fn shutdown(&self) -> OTelSdkResult {
    match &self.0 {
      LogExporterKind::Otlp(e) => LogExporter::shutdown(e),
      LogExporterKind::Local(e) => LogExporter::shutdown(e),
    }
  }

  fn shutdown_with_timeout(&self, timeout: Duration) -> OTelSdkResult {
    match &self.0 {
      LogExporterKind::Otlp(e) => LogExporter::shutdown_with_timeout(e, timeout),
      LogExporterKind::Local(e) => LogExporter::shutdown_with_timeout(e, timeout),
    }
  }

  fn event_enabled(&self, level: Severity, target: &str, name: Option<&str>) -> bool {
    match &self.0 {
      LogExporterKind::Otlp(e) => e.event_enabled(level, target, name),
      LogExporterKind::Local(e) => e.event_enabled(level, target, name),
    }
  }

  fn set_resource(&mut self, resource: &Resource) {
    match &mut self.0 {
      LogExporterKind::Otlp(e) => LogExporter::set_resource(e, resource),
      LogExporterKind::Local(e) => LogExporter::set_resource(e, resource),
    }
  }
}

#[derive(Debug)]
pub struct OtelSpanExporter(SpanExporterKind);

// `SpanExporter` isn't object-safe, so this implements manual dispatch.
#[expect(clippy::large_enum_variant)]
#[derive(Debug)]
enum SpanExporterKind {
  Otlp(opentelemetry_otlp::SpanExporter),
  Local(LocalOtelExporter),
}

impl SpanExporter for OtelSpanExporter {
  async fn export(&self, batch: Vec<SpanData>) -> OTelSdkResult {
    match &self.0 {
      SpanExporterKind::Otlp(e) => SpanExporter::export(e, batch).await,
      SpanExporterKind::Local(e) => SpanExporter::export(e, batch).await,
    }
  }

  fn shutdown(&mut self) -> OTelSdkResult {
    match &mut self.0 {
      SpanExporterKind::Otlp(e) => SpanExporter::shutdown(e),
      SpanExporterKind::Local(e) => SpanExporter::shutdown(e),
    }
  }

  fn shutdown_with_timeout(&mut self, timeout: Duration) -> OTelSdkResult {
    match &mut self.0 {
      SpanExporterKind::Otlp(e) => SpanExporter::shutdown_with_timeout(e, timeout),
      SpanExporterKind::Local(e) => SpanExporter::shutdown_with_timeout(e, timeout),
    }
  }

  fn force_flush(&mut self) -> OTelSdkResult {
    match &mut self.0 {
      SpanExporterKind::Otlp(e) => SpanExporter::force_flush(e),
      SpanExporterKind::Local(e) => SpanExporter::force_flush(e),
    }
  }

  fn set_resource(&mut self, resource: &Resource) {
    match &mut self.0 {
      SpanExporterKind::Otlp(e) => SpanExporter::set_resource(e, resource),
      SpanExporterKind::Local(e) => SpanExporter::set_resource(e, resource),
    }
  }
}
