use std::error::Error;

use crate::core::{Instant, Request};
use crate::email::EmailAddress;
use crate::password::PasswordHash;
use crate::types::WeakError;
use crate::user::{CompleteSimpleUser, UserDisplayName, Username};

#[derive(Debug, thiserror::Error)]
pub enum CreateUserError {
  #[error("insufficient permission to create user")]
  Forbidden,
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl CreateUserError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct CreateUserOptions {
  pub now: Instant,
  pub display_name: UserDisplayName,
  pub email: Option<EmailAddress>,
  pub username: Option<Username>,
  pub password: Option<PasswordHash>,
}

impl Request for CreateUserOptions {
  type Response = Result<CompleteSimpleUser, CreateUserError>;
}
