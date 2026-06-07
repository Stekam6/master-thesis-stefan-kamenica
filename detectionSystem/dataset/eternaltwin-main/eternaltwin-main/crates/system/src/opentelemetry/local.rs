use core::fmt;
use eternaltwin_core::shared_write::SharedWrite;
use opentelemetry::InstrumentationScope;
use opentelemetry_sdk::Resource;
use opentelemetry_sdk::error::{OTelSdkError, OTelSdkResult};
use opentelemetry_sdk::logs::{LogBatch, LogExporter, SdkLogRecord};
use opentelemetry_sdk::trace::{SpanData, SpanExporter};
use std::io;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;

pub trait LocalOtelFormatter: Send + Sync {
  fn name(&self) -> &'static str;

  fn format_span(&self, buffer: &mut Vec<u8>, resource: &Resource, span: &SpanData) -> fmt::Result;

  fn format_log(
    &self,
    buffer: &mut Vec<u8>,
    resource: &Resource,
    record: &SdkLogRecord,
    instr: &InstrumentationScope,
  ) -> fmt::Result;
}

pub struct LocalOtelExporter {
  writer: Arc<dyn SharedWrite>,
  formatter: Box<dyn LocalOtelFormatter>,
  resource: Resource,
  was_shutdown: AtomicBool,
}

impl LocalOtelExporter {
  pub fn new(writer: Arc<dyn SharedWrite>, formatter: Box<dyn LocalOtelFormatter>) -> Self {
    Self {
      writer,
      formatter,
      resource: Resource::builder_empty().build(),
      was_shutdown: AtomicBool::new(false),
    }
  }

  fn check_shutdown(&self) -> OTelSdkResult {
    if self.was_shutdown.load(Ordering::Acquire) {
      Err(OTelSdkError::AlreadyShutdown)
    } else {
      Ok(())
    }
  }

  fn do_shutdown(&self) -> OTelSdkResult {
    if self.was_shutdown.fetch_and(true, Ordering::AcqRel) {
      Err(OTelSdkError::AlreadyShutdown)
    } else {
      self.do_flush()
    }
  }

  fn do_flush(&self) -> OTelSdkResult {
    let res = self.writer.flush();
    res.map_err(|e| OTelSdkError::InternalFailure(format!("flush failed: {e}")))
  }

  fn write_error(&self, err: io::Error) -> OTelSdkError {
    OTelSdkError::InternalFailure(format!("write failed: {err}"))
  }

  fn format_error(&self, err: fmt::Error) -> OTelSdkError {
    let name = self.formatter.name();
    OTelSdkError::InternalFailure(format!("{name} formatting failed: {err}"))
  }
}

impl fmt::Debug for LocalOtelExporter {
  fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
    f.write_str(self.formatter.name())?;
    f.write_str("(...)")
  }
}

impl SpanExporter for LocalOtelExporter {
  async fn export(&self, batch: Vec<SpanData>) -> OTelSdkResult {
    self.check_shutdown()?;

    let mut buffer = Vec::new();
    for span in &batch {
      buffer.clear();
      self
        .formatter
        .format_span(&mut buffer, &self.resource, span)
        .map_err(|e| self.format_error(e))?;
      buffer.push(b'\n');
      self.writer.write_atomic(&buffer).map_err(|e| self.write_error(e))?;
    }

    // Make sure to flush if `self` was concurrently shutdown.
    if self.check_shutdown().is_err() {
      self.do_flush()?;
    }

    Ok(())
  }

  fn shutdown(&mut self) -> OTelSdkResult {
    self.do_shutdown()
  }

  fn shutdown_with_timeout(&mut self, _timeout: Duration) -> OTelSdkResult {
    self.do_shutdown()
  }

  fn force_flush(&mut self) -> OTelSdkResult {
    self.check_shutdown()?;
    self.do_flush()
  }

  fn set_resource(&mut self, resource: &Resource) {
    self.resource.clone_from(resource);
  }
}

impl LogExporter for LocalOtelExporter {
  async fn export(&self, batch: LogBatch<'_>) -> OTelSdkResult {
    self.check_shutdown()?;

    let mut buffer = Vec::new();
    for (record, instrumentation) in batch.iter() {
      buffer.clear();
      self
        .formatter
        .format_log(&mut buffer, &self.resource, record, instrumentation)
        .map_err(|e| self.format_error(e))?;
      buffer.push(b'\n');
      self.writer.write_atomic(&buffer).map_err(|e| self.write_error(e))?;
    }

    // Make sure to flush if `self` was concurrently shutdown.
    if self.check_shutdown().is_err() {
      self.do_flush()?;
    }

    Ok(())
  }

  fn shutdown(&self) -> OTelSdkResult {
    self.check_shutdown()?;
    self.do_flush()
  }

  fn shutdown_with_timeout(&self, _timeout: Duration) -> OTelSdkResult {
    self.do_shutdown()
  }

  fn set_resource(&mut self, resource: &Resource) {
    self.resource.clone_from(resource);
  }
}
