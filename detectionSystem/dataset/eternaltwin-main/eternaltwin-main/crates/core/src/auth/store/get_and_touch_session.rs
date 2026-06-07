use crate::auth::SessionId;
use crate::auth::store::RawSession;
use crate::core::Request;
use crate::types::WeakError;

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct GetAndTouchSession {
  pub session: SessionId,
}

impl Request for GetAndTouchSession {
  type Response = Result<Option<RawSession>, WeakError>;
}
