use crate::output::OutFormat;
use eternaltwin_config::{Config, ConfigSource};
use eternaltwin_core::shared_write::SharedWrite;
use eternaltwin_log::Sink;
use serde::{Deserialize, Serialize};
use std::borrow::Cow;
use url::Url;

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
pub struct Version {
  pub eternaltwin: Cow<'static, str>,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
pub struct StartEvent {
  pub version: Version,
  pub exe: Url,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize)]
pub struct ConfigEvent {
  pub config: Box<Config<ConfigSource>>,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize)]
#[serde(tag = "event")]
pub enum ServerEvent {
  Start(StartEvent),
  Config(ConfigEvent),
}

pub enum AnyServerEventSink<TyOut> {
  Json(JsonServerEventSink<TyOut>),
  Jsonl(JsonlServerEventSink<TyOut>),
  Text(TextServerEventSink<TyOut>),
}

impl<TyOut> AnyServerEventSink<TyOut> {
  pub fn new(out: TyOut, format: OutFormat) -> Self {
    match format {
      OutFormat::Json => AnyServerEventSink::Json(JsonServerEventSink { out }),
      OutFormat::Jsonl => AnyServerEventSink::Jsonl(JsonlServerEventSink { out }),
      OutFormat::Text => AnyServerEventSink::Text(TextServerEventSink { out }),
    }
  }

  pub fn into_inner(self) -> TyOut {
    match self {
      Self::Json(sink) => sink.out,
      Self::Jsonl(sink) => sink.out,
      Self::Text(sink) => sink.out,
    }
  }
}

impl<'a, TyOut> Sink<&'a ServerEvent> for AnyServerEventSink<TyOut>
where
  TyOut: SharedWrite,
{
  fn send(&self, event: &'a ServerEvent) {
    match self {
      Self::Json(sink) => sink.send(event),
      Self::Jsonl(sink) => sink.send(event),
      Self::Text(sink) => sink.send(event),
    }
  }
}

pub struct JsonServerEventSink<TyOut> {
  out: TyOut,
}

impl<'a, TyOut> Sink<&'a ServerEvent> for JsonServerEventSink<TyOut>
where
  TyOut: SharedWrite,
{
  fn send(&self, item: &'a ServerEvent) {
    let mut buf: Vec<u8> = serde_json::to_vec_pretty(item).expect("failed to serialize server event");
    buf.push(b'\n');
    self.out.write_atomic(&buf).expect("failed to write server event");
  }
}

pub struct JsonlServerEventSink<TyOut> {
  out: TyOut,
}

impl<'a, TyOut> Sink<&'a ServerEvent> for JsonlServerEventSink<TyOut>
where
  TyOut: SharedWrite,
{
  fn send(&self, item: &'a ServerEvent) {
    let mut buf: Vec<u8> = serde_json::to_vec(item).expect("failed to serialize server event");
    buf.push(b'\n');
    self.out.write_atomic(&buf).expect("failed to write server event");
  }
}

pub struct TextServerEventSink<TyOut> {
  out: TyOut,
}

impl<'a, TyOut> Sink<&'a ServerEvent> for TextServerEventSink<TyOut>
where
  TyOut: SharedWrite,
{
  fn send(&self, event: &'a ServerEvent) {
    let message = match event {
      ServerEvent::Start(ev) => {
        format!(
          "start Eternaltwin server\nversion={}\nexecutable={}\n",
          ev.version.eternaltwin, ev.exe
        )
      }
      ServerEvent::Config(ev) => {
        format!(
          "resolved config:\n{}\n",
          serde_json::to_string_pretty(&ev).expect("failed to serialize config")
        )
      }
    };
    self
      .out
      .write_atomic(message.as_bytes())
      .expect("failed to write server event");
  }
}
