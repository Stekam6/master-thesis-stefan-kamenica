use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::HammerfestUserIdRef,
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestEvniUserError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestEvniUserError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TouchHammerfestEvniUser {
  pub now: Instant,
  pub user: HammerfestUserIdRef,
}

impl Request for TouchHammerfestEvniUser {
  type Response = Result<(), TouchHammerfestEvniUserError>;
}
