use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestServer, HammerfestUserId, StoredHammerfestUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum GetHammerfestUserError {
  #[error("hammerfest user not found")]
  NotFound,
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl GetHammerfestUserError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct GetHammerfestUser {
  pub server: HammerfestServer,
  pub id: HammerfestUserId,
  pub time: Option<Instant>,
}

impl Request for GetHammerfestUser {
  type Response = Result<Option<StoredHammerfestUser>, GetHammerfestUserError>;
}
