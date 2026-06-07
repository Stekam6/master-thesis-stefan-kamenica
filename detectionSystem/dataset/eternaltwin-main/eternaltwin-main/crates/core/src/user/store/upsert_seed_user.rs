use std::error::Error;

use crate::{
  core::{Instant, Request},
  email::EmailAddress,
  password::PasswordHash,
  types::WeakError,
  user::{CompleteSimpleUser, UserDisplayName, UserIdRef, UserRef, Username},
};

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
pub enum UpsertSeedUserError {
  #[error("username {:?} already used by user {}", .0, .1.id)]
  UsernameConflict(Username, UserIdRef),
  #[error("email {:?} already used by user {}", .0, .1.id)]
  EmailConflict(EmailAddress, UserIdRef),
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl UpsertSeedUserError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

// Store command
#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct UpsertSeedUserOptions {
  pub now: Instant,
  /// Ref uniquely identifying the user to upsert
  pub r#ref: UserRef,
  pub display_name: UserDisplayName,
  /// User name value to set
  /// - `None`: no username
  /// - `Some`: use provided value
  ///
  /// Errors on conflict.
  pub username: Option<Username>,
  pub email: Option<EmailAddress>,
  pub password: Option<PasswordHash>,
  pub is_administrator: bool,
}

impl Request for UpsertSeedUserOptions {
  type Response = Result<CompleteSimpleUser, UpsertSeedUserError>;
}
