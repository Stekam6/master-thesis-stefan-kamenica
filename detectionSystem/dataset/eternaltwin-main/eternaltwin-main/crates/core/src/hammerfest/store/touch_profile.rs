use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestProfile, HammerfestSessionUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestProfileError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestProfileError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct TouchHammerfestProfile {
  pub now: Instant,
  // TODO: should those *not* be options?
  pub session: Option<HammerfestSessionUser>,
  pub profile: Option<HammerfestProfile>,
}

impl Request for TouchHammerfestProfile {
  type Response = Result<(), TouchHammerfestProfileError>;
}
