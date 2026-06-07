use std::error::Error;

use crate::core::{Instant, Request};
use crate::types::WeakError;
use crate::user::{CompleteSimpleUser, ShortUser, SimpleUser, UserFields, UserId, UserRef};

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize), serde(untagged))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum GetUserResult {
  Complete(CompleteSimpleUser),
  Default(SimpleUser),
  Short(ShortUser),
}

impl GetUserResult {
  pub fn id(&self) -> UserId {
    match self {
      Self::Complete(u) => u.id,
      Self::Default(u) => u.id,
      Self::Short(u) => u.id,
    }
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum GetUserError {
  #[error("user not found")]
  NotFound,
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl GetUserError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct GetUserOptions {
  pub r#ref: UserRef,
  pub fields: UserFields,
  pub skip_deleted: bool,
  pub time: Option<Instant>,
}

impl Request for GetUserOptions {
  type Response = Result<GetUserResult, GetUserError>;
}
