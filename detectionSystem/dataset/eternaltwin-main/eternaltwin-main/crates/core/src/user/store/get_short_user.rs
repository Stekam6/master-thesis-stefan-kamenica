use std::error::Error;

use crate::{
  core::{Instant, Request},
  types::WeakError,
  user::{ShortUser, UserId, UserIdRef, UserRef},
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum GetShortUserError {
  #[error("Failed to get user for ref: {:?}", .0)]
  NotFound(UserRef),
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl GetShortUserError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct GetShortUserOptions {
  pub r#ref: UserRef,
  pub skip_deleted: bool,
  pub time: Option<Instant>,
}

impl Request for GetShortUserOptions {
  type Response = Result<ShortUser, GetShortUserError>;
}

impl From<UserRef> for GetShortUserOptions {
  fn from(r#ref: UserRef) -> Self {
    Self {
      r#ref,
      time: None,
      skip_deleted: false,
    }
  }
}

impl From<UserIdRef> for GetShortUserOptions {
  fn from(r: UserIdRef) -> Self {
    let r: UserRef = r.into();
    r.into()
  }
}

impl From<UserId> for GetShortUserOptions {
  fn from(id: UserId) -> Self {
    let r: UserRef = id.into();
    r.into()
  }
}
