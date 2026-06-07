use std::collections::BTreeMap;

use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestItemId, HammerfestSessionUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestInventoryError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestInventoryError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct TouchHammerfestInventory {
  pub now: Instant,
  pub session: HammerfestSessionUser,
  pub inventory: BTreeMap<HammerfestItemId, u32>,
}

impl Request for TouchHammerfestInventory {
  type Response = Result<(), TouchHammerfestInventoryError>;
}
