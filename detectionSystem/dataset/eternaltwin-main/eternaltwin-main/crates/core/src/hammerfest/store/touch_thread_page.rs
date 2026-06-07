use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestForumThreadPage, HammerfestSessionUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestForumThreadPageError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestForumThreadPageError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TouchHammerfestForumThreadPage {
  pub now: Instant,
  pub session: Option<HammerfestSessionUser>,
  pub page: HammerfestForumThreadPage,
}

impl Request for TouchHammerfestForumThreadPage {
  type Response = Result<(), TouchHammerfestForumThreadPageError>;
}
