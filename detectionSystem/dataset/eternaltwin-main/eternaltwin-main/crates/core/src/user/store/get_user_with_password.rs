use std::error::Error;

use crate::{
  core::{Instant, RawUserDot, Request},
  password::PasswordHash,
  types::WeakError,
  user::{UserDisplayNameVersions, UserFields, UserId, UserRef, UsernameVersions},
};

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[cfg_attr(feature = "serde", serde(tag = "type", rename = "User"))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct UserWithPassword {
  pub id: UserId,
  pub created_at: Instant,
  pub deleted: Option<RawUserDot>,
  pub is_administrator: bool,
  pub display_name: UserDisplayNameVersions,
  pub username: UsernameVersions,
  pub password: Option<PasswordHash>,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum GetUserWithPasswordError {
  #[error("Failed to get user for ref: {:?}", .0)]
  NotFound(UserRef),
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl GetUserWithPasswordError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct GetUserWithPassword {
  pub r#ref: UserRef,
  pub fields: UserFields,
  pub skip_deleted: bool,
  pub time: Instant,
}

impl Request for GetUserWithPassword {
  type Response = Result<UserWithPassword, GetUserWithPasswordError>;
}
