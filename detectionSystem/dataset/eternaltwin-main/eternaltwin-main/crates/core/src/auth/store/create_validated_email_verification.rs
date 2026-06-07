use crate::core::{Instant, Request};
use crate::email::EmailAddress;
use crate::types::WeakError;
use crate::user::UserIdRef;

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct CreateValidatedEmailVerification {
  pub user: UserIdRef,
  pub email: EmailAddress,
  pub token_issued_at: Instant,
}

impl Request for CreateValidatedEmailVerification {
  type Response = Result<(), WeakError>;
}
