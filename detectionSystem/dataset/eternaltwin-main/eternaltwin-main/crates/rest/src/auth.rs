use crate::EternaltwinSystem;
use crate::extract::{Extractor, SESSION_COOKIE, SecureClientIp};
use axum::extract::Query;
use axum::http::StatusCode;
use axum::response::{IntoResponse, Response};
use axum::routing::get;
use axum::{Extension, Json, Router};
use axum_extra::extract::CookieJar;
use axum_extra::extract::cookie::Cookie;
use cookie::Expiration;
use cookie::time::OffsetDateTime;
use eternaltwin_core::auth::AuthContext;
use eternaltwin_core::auth::store::RawUserCredentials;
use eternaltwin_core::types::WeakError;
use eternaltwin_core::user::User;
use eternaltwin_services::auth::{AuthenticateUserWithPasswordError, RawLoginWithCredentialsError};
use serde::{Deserialize, Serialize};
use serde_json::{Value as JsonValue, json};
use thiserror::Error;

pub fn router() -> Router<()> {
  Router::new().route("/self", get(get_self).put(set_self).delete(delete_self))
}

async fn get_self(acx: Extractor<AuthContext>) -> Json<AuthContext> {
  Json(acx.value())
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
struct SetSelfQuery {
  method: Option<SetSelfMethod>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
enum SetSelfMethod {
  Etwin,
}

#[derive(Debug, Error)]
enum SetSelfError {
  #[error("bad request")]
  BadRequest(#[from] serde_json::Error),
  #[error("failed raw login")]
  RawLogin(#[from] RawLoginWithCredentialsError),
  #[error("internal error")]
  Internal(#[from] WeakError),
}

impl IntoResponse for SetSelfError {
  fn into_response(self) -> Response {
    // TODO: Better errors and status here
    let (status, msg) = match &self {
      Self::BadRequest(_) => (StatusCode::BAD_REQUEST, "bad request"),
      Self::RawLogin(RawLoginWithCredentialsError::LoginFormat(_)) => (StatusCode::BAD_REQUEST, "malformed login"),
      Self::RawLogin(RawLoginWithCredentialsError::AuthenticateUserWithPassword(
        AuthenticateUserWithPasswordError::WrongPassword | AuthenticateUserWithPasswordError::UserHasNoPassword,
      )) => (StatusCode::UNAUTHORIZED, "wrong password"),
      Self::RawLogin(RawLoginWithCredentialsError::AuthenticateUserWithPassword(
        AuthenticateUserWithPasswordError::UserNotFound,
      )) => (StatusCode::UNAUTHORIZED, "user not found for the provided login"),
      Self::RawLogin(RawLoginWithCredentialsError::AuthenticateUserWithPassword(
        AuthenticateUserWithPasswordError::UserDeleted,
      )) => (StatusCode::UNAUTHORIZED, "user no longer exists for the provided login"),
      Self::RawLogin(RawLoginWithCredentialsError::AuthenticateUserWithPassword(
        AuthenticateUserWithPasswordError::GetUserWithPassword(_) | AuthenticateUserWithPasswordError::GetUser(_),
      )) => (
        StatusCode::INTERNAL_SERVER_ERROR,
        "internal failure while checking user credentials",
      ),
      Self::RawLogin(RawLoginWithCredentialsError::CreateSession(_)) => {
        (StatusCode::INTERNAL_SERVER_ERROR, "failed to persist user session")
      }
      Self::RawLogin(RawLoginWithCredentialsError::GetLinksFromEtwin(_)) => {
        (StatusCode::INTERNAL_SERVER_ERROR, "failed to load linked user accounts")
      }
      Self::RawLogin(RawLoginWithCredentialsError::ResolveLinks(_)) => (
        StatusCode::INTERNAL_SERVER_ERROR,
        "failed to resolve linked user accounts",
      ),
      Self::Internal(_) => (StatusCode::INTERNAL_SERVER_ERROR, "internal error"),
    };
    (status, Json(json!({ "error": msg }))).into_response()
  }
}

async fn set_self(
  Extension(api): Extension<EternaltwinSystem>,
  SecureClientIp(client_ip): SecureClientIp,
  Query(query): Query<SetSelfQuery>,
  jar: CookieJar,
  Json(body): Json<JsonValue>,
) -> Result<(CookieJar, Json<User>), SetSelfError> {
  let user_and_session = match query.method {
    None | Some(SetSelfMethod::Etwin) => {
      let credentials: RawUserCredentials = serde_json::from_value(body)?;
      api
        .auth
        .raw_login_with_credentials(&credentials, Some(client_ip))
        .await?
    }
  };
  let cookie = Cookie::build((SESSION_COOKIE, user_and_session.session.id.to_string()))
    .path("/")
    .http_only(true)
    .build();
  Ok((jar.add(cookie), Json(user_and_session.user)))
}

async fn delete_self(jar: CookieJar) -> (CookieJar, Json<AuthContext>) {
  let cookie = Cookie::build((SESSION_COOKIE, "".to_string()))
    .path("/")
    .http_only(true)
    .expires(Expiration::DateTime(OffsetDateTime::UNIX_EPOCH))
    .build();
  (jar.add(cookie), Json(AuthContext::guest()))
}

#[cfg(test)]
mod tests {
  use crate::app;
  use crate::clock::RestClock;
  use crate::extract::AuthLogger;
  use crate::test::{RouterExt, create_api};
  use axum::Extension;
  use axum::extract::ConnectInfo;
  use axum::http::StatusCode;
  use eternaltwin_core::auth::AuthContext;
  use eternaltwin_core::auth::store::{RawUserCredentials, RegisterWithUsernameOptions};
  use eternaltwin_core::core::Instant;
  use eternaltwin_core::link::VersionedLinks;
  use eternaltwin_core::password::Password;
  use eternaltwin_core::user::{User, UserDisplayNameVersion, UserDisplayNameVersions};
  use eternaltwin_log::NoopLogger;
  use std::net::SocketAddr;
  use std::str::FromStr;
  use std::sync::Arc;

  #[tokio::test]
  async fn test_register_a_user_and_authenticate_back() {
    let api = create_api().await;
    let logger = AuthLogger(Arc::new(NoopLogger));
    let router = app(api)
      .layer(Extension(logger))
      .layer(Extension(ConnectInfo(SocketAddr::from_str("[::1]:50320").unwrap())));
    let mut client = router.client();

    {
      let req = axum::http::Request::builder()
        .method("PUT")
        .uri("/api/v1/clock")
        .header("Content-Type", "application/json")
        .body(axum::body::Body::from(
          serde_json::to_string(&RestClock {
            time: Instant::ymd_hms(2021, 1, 1, 0, 0, 0),
          })
          .unwrap(),
        ))
        .unwrap();

      let res = client.send(req).await;
      let actual_status = res.status();
      assert_eq!(actual_status, StatusCode::OK);
    }
    let alice = {
      let req = axum::http::Request::builder()
        .method("POST")
        .uri("/api/v1/users")
        .header("Content-Type", "application/json")
        .body(axum::body::Body::from(
          serde_json::to_string(&RegisterWithUsernameOptions {
            username: "alice".parse().unwrap(),
            display_name: "Alice".parse().unwrap(),
            password: Password::from("aaaaaaaaaa"),
          })
          .unwrap(),
        ))
        .unwrap();

      let res = client.send(req).await;
      assert_eq!(res.status(), StatusCode::OK);
      let body = axum::body::to_bytes(res.into_body(), 1024 * 1024)
        .await
        .expect("read body")
        .to_vec();

      let body: &str = std::str::from_utf8(body.as_slice()).unwrap();
      serde_json::from_str::<User>(body).unwrap()
    };
    let mut client = router.client();
    {
      let req = axum::http::Request::builder()
        .method("GET")
        .uri("/api/v1/auth/self")
        .header("Content-Type", "application/json")
        .body(axum::body::Body::empty())
        .unwrap();

      let res = client.send(req).await;
      assert_eq!(res.status(), StatusCode::OK);
      let body = axum::body::to_bytes(res.into_body(), 1024 * 1024)
        .await
        .expect("read body")
        .to_vec();

      let body: &str = std::str::from_utf8(body.as_slice()).unwrap();
      let actual: AuthContext = serde_json::from_str(body).unwrap();
      let expected = AuthContext::guest();
      assert_eq!(actual, expected);
    }
    {
      let req = axum::http::Request::builder()
        .method("PUT")
        .uri("/api/v1/auth/self?method=Etwin")
        .header("Content-Type", "application/json")
        .body(axum::body::Body::from(
          serde_json::to_string(&RawUserCredentials {
            login: "alice".to_string(),
            password: b"aaaaaaaaaa".as_slice().into(),
          })
          .unwrap(),
        ))
        .unwrap();

      let res = client.send(req).await;
      assert_eq!(res.status(), StatusCode::OK);
      let body = axum::body::to_bytes(res.into_body(), 1024 * 1024)
        .await
        .expect("read body")
        .to_vec();

      let body: &str = std::str::from_utf8(body.as_slice()).unwrap();
      let actual: User = serde_json::from_str(body).unwrap();
      let expected = User {
        id: alice.id,
        created_at: Instant::ymd_hms(2021, 1, 1, 0, 0, 0),
        deleted_at: None,
        display_name: UserDisplayNameVersions {
          current: UserDisplayNameVersion {
            value: "Alice".parse().unwrap(),
          },
        },
        is_administrator: true,
        links: VersionedLinks::default(),
      };
      assert_eq!(actual, expected);
    }
  }
}
