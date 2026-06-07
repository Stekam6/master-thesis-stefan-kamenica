use crate::opentelemetry::local::{LocalOtelExporter, LocalOtelFormatter};
use core::fmt;
use eternaltwin_core::core::{FinitePeriod, Instant};
use eternaltwin_core::fmt::FmtBuffer;
use eternaltwin_core::shared_write::SharedWrite;
use opentelemetry::logs::AnyValue;
use opentelemetry::trace::SpanId;
use opentelemetry::{Array, InstrumentationScope, TraceId, Value};
use opentelemetry_sdk::Resource;
use opentelemetry_sdk::logs::SdkLogRecord;
use opentelemetry_sdk::trace::SpanData;
use std::sync::Arc;

pub fn new_exporter(write: Arc<dyn SharedWrite>) -> LocalOtelExporter {
  LocalOtelExporter::new(write, Box::new(JsonlFormatter))
}

struct JsonlFormatter;

impl LocalOtelFormatter for JsonlFormatter {
  fn name(&self) -> &'static str {
    "jsonl"
  }

  fn format_span(&self, buffer: &mut Vec<u8>, resource: &Resource, span: &SpanData) -> fmt::Result {
    let span = JsonSpan::new(resource, span);
    let len = buffer.len();
    if let Err(err) = serde_json::to_writer(&mut *buffer, &span) {
      // Write a fallback message on error.
      buffer.truncate(len);
      write!(FmtBuffer::from_vec(buffer), "[ERROR] Failed to serialize span: {err}")
    } else {
      Ok(())
    }
  }

  fn format_log(
    &self,
    buffer: &mut Vec<u8>,
    resource: &Resource,
    record: &SdkLogRecord,
    instr: &InstrumentationScope,
  ) -> fmt::Result {
    let log = JsonlLog::new(resource, instr, record);
    let len = buffer.len();
    if let Err(err) = serde_json::to_writer(&mut *buffer, &log) {
      // Write a fallback message on error.
      buffer.truncate(len);
      write!(FmtBuffer::from_vec(buffer), "[ERROR] Failed to serialize log: {err}")
    } else {
      Ok(())
    }
  }
}

#[derive(Debug, Clone, serde::Serialize)]
pub struct JsonSpan<'a> {
  trace_id: String,
  span_id: String,
  parent_span_id: Option<String>,
  name: &'a str,
  period: FinitePeriod,
  attributes: Vec<(&'a str, SerializableValue<'a>)>, // todo: trace_state, flags, kind, dropped_attributes_count, events, dropped_events_count, links, dropped_links_count, status
}

impl<'a> JsonSpan<'a> {
  pub fn new(resource: &'a Resource, span: &'a SpanData) -> Self {
    Self {
      trace_id: span.span_context.trace_id().to_string(),
      span_id: span.span_context.span_id().to_string(),
      parent_span_id: if span.parent_span_id == SpanId::INVALID {
        None
      } else {
        Some(span.parent_span_id.to_string())
      },
      name: span.name.as_ref(),
      period: FinitePeriod {
        start: Instant::from_system(span.start_time),
        end: Instant::from_system(span.end_time),
      },
      attributes: resource
        .iter()
        .chain(span.attributes.iter().map(|kv| (&kv.key, &kv.value)))
        .map(|(key, value)| (key.as_str(), SerializableValue(value)))
        .collect(),
    }
  }
}

#[derive(Copy, Clone)]
struct SerializableValue<'a>(&'a Value);

impl fmt::Debug for SerializableValue<'_> {
  fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
    fmt::Debug::fmt(self.0, f)
  }
}

impl serde::Serialize for SerializableValue<'_> {
  fn serialize<S: serde::Serializer>(&self, s: S) -> Result<S::Ok, S::Error> {
    match self.0 {
      Value::Bool(v) => v.serialize(s),
      Value::I64(v) => v.serialize(s),
      Value::F64(v) => v.serialize(s),
      Value::String(v) => v.as_str().serialize(s),
      Value::Array(Array::Bool(v)) => s.collect_seq(v.iter()),
      Value::Array(Array::I64(v)) => s.collect_seq(v.iter()),
      Value::Array(Array::F64(v)) => s.collect_seq(v.iter()),
      Value::Array(Array::String(v)) => s.collect_seq(v.iter().map(|e| e.as_str())),
      v => Err(serde::ser::Error::custom(format_args!(
        "unknown otel value type: {v:?}"
      ))),
    }
  }
}

#[derive(Copy, Clone)]
struct SerializableAnyValue<'a>(&'a AnyValue);

impl fmt::Debug for SerializableAnyValue<'_> {
  fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
    fmt::Debug::fmt(self.0, f)
  }
}

impl serde::Serialize for SerializableAnyValue<'_> {
  fn serialize<S: serde::Serializer>(&self, s: S) -> Result<S::Ok, S::Error> {
    match self.0 {
      AnyValue::Int(v) => v.serialize(s),
      AnyValue::Double(v) => v.serialize(s),
      AnyValue::String(v) => v.as_str().serialize(s),
      AnyValue::Boolean(v) => v.serialize(s),
      AnyValue::Bytes(v) => v.serialize(s),
      AnyValue::ListAny(v) => s.collect_seq(v.iter().map(SerializableAnyValue)),
      AnyValue::Map(v) => s.collect_map(v.iter().map(|(k, v)| (k.as_str(), SerializableAnyValue(v)))),
      v => Err(serde::ser::Error::custom(format_args!(
        "unknown otel any value type: {v:?}"
      ))),
    }
  }
}

#[derive(Debug, Clone, serde::Serialize)]
struct JsonlLog<'l> {
  trace_id: String,
  span_id: String,
  event: Option<&'l str>,
  timestamp: Option<Instant>,
  observed_timestamp: Option<Instant>,
  attributes: Vec<(&'l str, SerializableValue<'l>)>, // todo: trace_state, flags, kind, dropped_attributes_count, events, dropped_events_count, links, dropped_links_count, status
  any_attributes: Vec<(&'l str, SerializableAnyValue<'l>)>, // todo: trace_state, flags, kind, dropped_attributes_count, events, dropped_events_count, links, dropped_links_count, status
}

impl<'l> JsonlLog<'l> {
  pub fn new(resource: &'l Resource, _scope: &'l InstrumentationScope, record: &'l SdkLogRecord) -> Self {
    Self {
      trace_id: record
        .trace_context()
        .map(|tcx| tcx.trace_id)
        .unwrap_or(TraceId::INVALID)
        .to_string(),
      span_id: record
        .trace_context()
        .map(|tcx| tcx.span_id)
        .unwrap_or(SpanId::INVALID)
        .to_string(),
      event: record.event_name(),
      timestamp: record.observed_timestamp().map(Instant::from_system),
      observed_timestamp: record.observed_timestamp().map(Instant::from_system),
      attributes: resource
        .iter()
        .map(|(key, value)| (key.as_str(), SerializableValue(value)))
        .collect(),
      any_attributes: record
        .attributes_iter()
        .map(|(key, value)| (key.as_str(), SerializableAnyValue(value)))
        .collect(),
    }
  }
}
