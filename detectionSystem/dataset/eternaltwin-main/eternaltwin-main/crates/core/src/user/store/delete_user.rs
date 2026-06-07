use std::error::Error;

use crate::{
  core::{Instant, Request},
  types::WeakError,
  user::{CompleteSimpleUser, UserIdRef},
};

#[derive(Debug, PartialEq, Eq, thiserror::Error)]
pub enum DeleteUserError {
  #[error("failed to find user to delete for ref: {:?}", .0)]
  NotFound(UserIdRef),
  #[error("user is already deleted for ref: {:?}", .0)]
  Gone(UserIdRef),
  #[error("insufficient permission to delete user")]
  Forbidden,
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl DeleteUserError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct DeleteUser {
  pub actor: UserIdRef,
  pub user: UserIdRef,
  pub now: Instant,
}

impl Request for DeleteUser {
  type Response = Result<CompleteSimpleUser, DeleteUserError>;
}
