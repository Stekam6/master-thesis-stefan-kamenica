use crate::core::Request;
use crate::types::WeakError;
use crate::user::UserIdRef;

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct DeleteAllSessions {
  pub user: UserIdRef,
}

impl Request for DeleteAllSessions {
  type Response = Result<(), WeakError>;
}
