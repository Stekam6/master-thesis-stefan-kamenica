use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestServer, HammerfestSessionKey, ShortHammerfestUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestSessionError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestSessionError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TouchHammerfestSession {
  pub now: Instant,
  pub server: HammerfestServer,
  pub key: HammerfestSessionKey,
  pub user: Option<ShortHammerfestUser>,
}

impl Request for TouchHammerfestSession {
  type Response = Result<(), TouchHammerfestSessionError>;
}
