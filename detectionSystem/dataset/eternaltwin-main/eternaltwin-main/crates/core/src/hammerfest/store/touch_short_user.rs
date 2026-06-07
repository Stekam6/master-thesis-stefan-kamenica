use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestServer, HammerfestUserId, HammerfestUsername, ShortHammerfestUser, StoredHammerfestUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestShortUserError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestShortUserError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TouchShortHammerfestUser {
  pub now: Instant,
  pub server: HammerfestServer,
  pub id: HammerfestUserId,
  pub username: HammerfestUsername,
}

impl From<TouchShortHammerfestUser> for ShortHammerfestUser {
  fn from(value: TouchShortHammerfestUser) -> Self {
    Self {
      server: value.server,
      id: value.id,
      username: value.username,
    }
  }
}

impl Request for TouchShortHammerfestUser {
  type Response = Result<StoredHammerfestUser, TouchHammerfestShortUserError>;
}
