use std::error::Error;

use crate::{
  core::{Instant, Request},
  types::WeakError,
  user::UserIdRef,
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum UpdateUserTosError {
  #[error("Failed to update user ToS for ref: {:?}", .0)]
  NotFound(UserIdRef),
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl UpdateUserTosError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct UpdateUserTosOptions {
  pub r#ref: UserIdRef,
  pub now: Instant,
  pub is_tos_accepted: bool,
}

impl Request for UpdateUserTosOptions {
  type Response = Result<(), UpdateUserTosError>;
}
