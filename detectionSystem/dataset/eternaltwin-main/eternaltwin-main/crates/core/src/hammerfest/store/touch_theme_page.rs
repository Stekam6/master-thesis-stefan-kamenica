use thiserror::Error;

use crate::{
  core::{Instant, Request},
  hammerfest::{HammerfestForumThemePage, HammerfestSessionUser},
  types::WeakError,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum TouchHammerfestForumThemePageError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl TouchHammerfestForumThemePageError {
  pub fn other<E: std::error::Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TouchHammerfestForumThemePage {
  pub now: Instant,
  pub session: Option<HammerfestSessionUser>,
  pub page: HammerfestForumThemePage,
}

impl Request for TouchHammerfestForumThemePage {
  type Response = Result<(), TouchHammerfestForumThemePageError>;
}
