use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestGodchild, HammerfestSessionUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestGodchildrenError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestGodchildrenError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TouchHammerfestGodchildren {
  pub now: Instant,
  pub session: HammerfestSessionUser,
  pub godchildren: Vec<HammerfestGodchild>,
}

impl Request for TouchHammerfestGodchildren {
  type Response = Result<(), TouchHammerfestGodchildrenError>;
}
