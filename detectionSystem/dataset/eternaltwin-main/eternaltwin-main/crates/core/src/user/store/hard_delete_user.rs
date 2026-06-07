use std::error::Error;

use crate::{
  core::{Instant, Request},
  types::WeakError,
  user::UserIdRef,
};

#[derive(Debug, PartialEq, Eq, thiserror::Error)]
pub enum HardDeleteUserError {
  #[error("Failed to find user to delete for ref: {:?}", .0)]
  NotFound(UserIdRef),
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl HardDeleteUserError {
  pub fn other<E: 'static + Error + Send + Sync>(e: E) -> Self {
    Self::Other(WeakError::new(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct HardDeleteUser {
  pub actor: UserIdRef,
  pub user: UserIdRef,
  pub now: Instant,
}

impl Request for HardDeleteUser {
  type Response = Result<(), HardDeleteUserError>;
}
