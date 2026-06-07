use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestSession, HammerfestUserRef},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum GetHammerfestActiveSessionError {
  #[error("no active hammerfest session found")]
  NotFound,
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl GetHammerfestActiveSessionError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct GetHammerfestActiveSession {
  pub user: HammerfestUserRef,
  pub time: Option<Instant>,
}

impl Request for GetHammerfestActiveSession {
  type Response = Result<HammerfestSession, GetHammerfestActiveSessionError>;
}
