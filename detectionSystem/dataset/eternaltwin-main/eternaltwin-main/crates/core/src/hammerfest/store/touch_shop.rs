use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestSessionUser, HammerfestShop},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestShopError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestShopError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TouchHammerfestShop {
  pub now: Instant,
  pub session: HammerfestSessionUser,
  pub shop: HammerfestShop,
}

impl Request for TouchHammerfestShop {
  type Response = Result<(), TouchHammerfestShopError>;
}
