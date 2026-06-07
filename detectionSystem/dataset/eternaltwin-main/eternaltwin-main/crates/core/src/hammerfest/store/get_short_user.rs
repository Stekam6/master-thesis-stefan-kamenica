use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestServer, HammerfestUserId, ShortHammerfestUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum GetHammerfestShortUserError {
  #[error("hammerfest user not found")]
  NotFound,
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl GetHammerfestShortUserError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct GetHammerfestShortUser {
  pub server: HammerfestServer,
  pub id: HammerfestUserId,
  pub time: Option<Instant>,
}

impl Request for GetHammerfestShortUser {
  type Response = Result<ShortHammerfestUser, GetHammerfestShortUserError>;
}
