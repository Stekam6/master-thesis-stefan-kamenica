use std::error::Error;

use crate::{
  core::{Instant, Request},
  types::WeakError,
  user::{UserId, UserIdRef},
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum GetUserTosError {
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl GetUserTosError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[cfg_attr(feature = "serde", serde(tag = "type", rename = "GetUserTos"))]
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct UserWithTos {
  pub id: UserId,
  pub is_tos_accepted: bool,
  pub acceptation_date: Option<Instant>,
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct GetUserTos {
  pub r#ref: UserIdRef,
  pub time: Option<Instant>,
}

impl Request for GetUserTos {
  type Response = Result<UserWithTos, GetUserTosError>;
}
