use crate::auth::store::RawSession;
use crate::core::{Duration, Instant, Request};
use crate::types::WeakError;
use crate::user::UserIdRef;
use std::net::Ipv6Addr;

#[cfg_attr(feature = "serde", derive(serde::Serialize, serde::Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct CreateSession {
  pub now: Instant,
  pub user: UserIdRef,
  pub duration: Duration,
  pub ip: Option<Ipv6Addr>,
}

impl Request for CreateSession {
  type Response = Result<RawSession, WeakError>;
}
