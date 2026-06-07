use std::error::Error;

use crate::{
  core::{FinitePeriod, Instant, Request},
  password::PasswordHash,
  patch::SimplePatch,
  types::WeakError,
  user::{CompleteSimpleUser, UserDisplayName, UserIdRef, Username},
};

#[derive(Debug, thiserror::Error)]
pub enum UpdateUserError {
  #[error("failed to find user to update for ref: {0:?}")]
  NotFound(UserIdRef),
  #[error("failed to update user {0:?}, display_name locked during {1:?}, current time is {2}")]
  LockedDisplayName(UserIdRef, FinitePeriod, Instant),
  #[error("failed to update user {0:?}, username locked during {1:?}, current time is {2}")]
  LockedUsername(UserIdRef, FinitePeriod, Instant),
  #[error("failed to update user {0:?}, password locked during {1:?}, current time is {2}")]
  LockedPassword(UserIdRef, FinitePeriod, Instant),
  #[error(transparent)]
  Other(#[from] WeakError),
}

impl PartialEq for UpdateUserError {
  fn eq(&self, other: &Self) -> bool {
    match (self, other) {
      (UpdateUserError::NotFound(l), UpdateUserError::NotFound(r)) if l == r => true,
      (UpdateUserError::LockedDisplayName(l0, l1, l2), UpdateUserError::LockedDisplayName(r0, r1, r2))
        if (l0, l1, l2) == (r0, r1, r2) =>
      {
        true
      }
      (UpdateUserError::LockedUsername(l0, l1, l2), UpdateUserError::LockedUsername(r0, r1, r2))
        if (l0, l1, l2) == (r0, r1, r2) =>
      {
        true
      }
      (UpdateUserError::LockedPassword(l0, l1, l2), UpdateUserError::LockedPassword(r0, r1, r2))
        if (l0, l1, l2) == (r0, r1, r2) =>
      {
        true
      }
      _ => false,
    }
  }
}

impl UpdateUserError {
  pub fn other<E: Error>(e: E) -> Self {
    Self::Other(WeakError::wrap(e))
  }
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct UpdateUserPatch {
  #[cfg_attr(feature = "serde", serde(default, skip_serializing_if = "SimplePatch::is_skip"))]
  pub display_name: SimplePatch<UserDisplayName>,
  #[cfg_attr(feature = "serde", serde(default, skip_serializing_if = "SimplePatch::is_skip"))]
  pub username: SimplePatch<Option<Username>>,
  #[cfg_attr(feature = "serde", serde(default, skip_serializing_if = "SimplePatch::is_skip"))]
  pub password: SimplePatch<Option<PasswordHash>>,
}

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct UpdateUserOptions {
  pub actor: UserIdRef,
  pub r#ref: UserIdRef,
  pub skip_rate_limit: bool,
  pub patch: UpdateUserPatch,
  pub now: Instant,
}

impl Request for UpdateUserOptions {
  type Response = Result<CompleteSimpleUser, UpdateUserError>;
}
