use crate::EternaltwinSystem;
use crate::extract::{Extractor, SESSION_COOKIE, SecureClientIp};
use axum::extract::Path;
use axum::http::StatusCode;
use axum::response::{IntoResponse, Response};
use axum::routing::{delete, get, post, put};
use axum::{Extension, Json, Router};
use axum_extra::extract::CookieJar;
use axum_extra::extract::cookie::Cookie;
use eternaltwin_core::auth::AuthContext;
use eternaltwin_core::auth::store::{RegisterWithUsernameOptions, RegisterWithVerifiedEmailOptions};
use eternaltwin_core::declare_new_enum;
use eternaltwin_core::dinoparc::{DinoparcServer, DinoparcUserId, DinoparcUserIdRef, ShortDinoparcUser};
use eternaltwin_core::hammerfest::{HammerfestServer, HammerfestUserId, HammerfestUserIdRef, ShortHammerfestUser};
use eternaltwin_core::link::VersionedLink;
use eternaltwin_core::twinoid::{ShortTwinoidUser, TwinoidUserId, TwinoidUserIdRef};
use eternaltwin_core::types::WeakError;
use eternaltwin_core::user::store::get_user_tos::UserWithTos;
use eternaltwin_core::user::{
  CompleteUser, EnableUser, EnableUserOut, LinkToDinoparcOptions, LinkToDinoparcWithRefOptions,
  LinkToHammerfestOptions, LinkToHammerfestWithRefOptions, LinkToTwinoidOptions, LinkToTwinoidWithRefOptions,
  UnlinkFromDinoparcOptions, UnlinkFromHammerfestOptions, UnlinkFromTwinoidOptions, User, UserId,
};
use eternaltwin_services::user::{
  DeleteUserOptions, GetUserOptions, GetUserResult, GetUserTosOptions, LinkToDinoparcError, LinkToHammerfestError,
  LinkToTwinoidError, UnlinkFromDinoparcError, UnlinkFromHammerfestError, UnlinkFromTwinoidError, UpdateUserOptions,
  UpdateUserPatch,
};
use serde::{Deserialize, Serialize};
use serde_json::{Value as JsonValue, json};
use thiserror::Error;

pub fn router() -> Router<()> {
  Router::new()
    .route("/", post(create_user))
    .route("/:user_id", get(get_user).patch(update_user).delete(delete_user))
    .route("/:user_id/links/:remote", put(set_link).delete(delete_link))
    .route("/:user_id/tos", get(get_tos).post(create_tos))
    .route("/:user_id/deleted_at", delete(enable_user))
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
#[serde(untagged)]
enum CreateUserBody {
  Email(RegisterWithVerifiedEmailOptions),
  Username(RegisterWithUsernameOptions),
}

#[derive(Debug, Error)]
enum CreateUserError {
  #[error("internal error")]
  Internal(#[from] WeakError),
}

impl IntoResponse for CreateUserError {
  fn into_response(self) -> Response {
    (StatusCode::INTERNAL_SERVER_ERROR, self.to_string()).into_response()
  }
}

async fn create_user(
  Extension(api): Extension<EternaltwinSystem>,
  SecureClientIp(client_ip): SecureClientIp,
  jar: CookieJar,
  Json(body): Json<CreateUserBody>,
) -> Result<(StatusCode, CookieJar, Json<User>), CreateUserError> {
  let result = match body {
    CreateUserBody::Email(options) => api.auth.register_with_verified_email(&options, Some(client_ip)).await?,
    CreateUserBody::Username(options) => api.auth.register_with_username(&options, Some(client_ip)).await?,
  };
  let cookie = Cookie::build((SESSION_COOKIE, result.session.id.to_string()))
    .path("/")
    .http_only(true)
    .build();
  Ok((StatusCode::OK, jar.add(cookie), Json(result.user)))
}

#[derive(Debug, Error)]
enum GetUserError {
  #[error("user not found")]
  NotFound,
  #[error("internal error")]
  Internal,
}

impl From<eternaltwin_services::user::GetUserError> for GetUserError {
  fn from(e: eternaltwin_services::user::GetUserError) -> Self {
    use eternaltwin_services::user::GetUserError::*;
    match e {
      NotFound => Self::NotFound,
      InternalStoreGetUser(e) => {
        dbg!(e);
        Self::Internal
      }
      InternalStoreGetLinksFromEtwin(e) => {
        dbg!(e);
        Self::Internal
      }
      InternalResolveLinks(e) => {
        dbg!(e);
        Self::Internal
      }
      InternalStoreGetUserWithPassword(e) => {
        dbg!(e);
        Self::Internal
      }
    }
  }
}

impl IntoResponse for GetUserError {
  fn into_response(self) -> Response {
    let status = match &self {
      Self::NotFound => StatusCode::NOT_FOUND,
      Self::Internal => StatusCode::INTERNAL_SERVER_ERROR,
    };
    (status, Json(json!({ "error": self.to_string() }))).into_response()
  }
}

async fn get_user(
  Extension(api): Extension<EternaltwinSystem>,
  acx: Extractor<AuthContext>,
  Path(user_id): Path<UserId>,
) -> Result<(StatusCode, Json<GetUserResult>), GetUserError> {
  let user: GetUserResult = api
    .user
    .get_user(
      &acx.value(),
      &GetUserOptions {
        r#ref: user_id.into(),
        time: None,
        skip_deleted: false,
      },
    )
    .await?;
  let status = if user.deleted_at().is_none() {
    StatusCode::OK
  } else {
    StatusCode::GONE
  };
  Ok((status, Json(user)))
}

#[derive(Debug, Error)]
enum UpdateUserError {
  #[error("forbidden")]
  Forbidden,
  #[error("internal error")]
  Internal,
}

impl From<eternaltwin_services::user::UpdateUserError> for UpdateUserError {
  fn from(e: eternaltwin_services::user::UpdateUserError) -> Self {
    use eternaltwin_services::user::UpdateUserError::*;
    match e {
      Forbidden => Self::Forbidden,
      Raw(_) => Self::Internal,
      Other(_) => Self::Internal,
      InternalResolveLinks(_) => Self::Internal,
      InternalGetUserWithPassword(_) => Self::Internal,
    }
  }
}

impl IntoResponse for UpdateUserError {
  fn into_response(self) -> Response {
    let status = match &self {
      Self::Forbidden => StatusCode::FORBIDDEN,
      Self::Internal => StatusCode::INTERNAL_SERVER_ERROR,
    };
    (status, Json(json!({ "error": self.to_string() }))).into_response()
  }
}

async fn update_user(
  Extension(api): Extension<EternaltwinSystem>,
  acx: Extractor<AuthContext>,
  Path(user_id): Path<UserId>,
  Json(options): Json<UpdateUserPatch>,
) -> Result<Json<CompleteUser>, UpdateUserError> {
  let user = api
    .user
    .update_user(
      acx.value(),
      UpdateUserOptions {
        r#ref: user_id.into(),
        patch: options,
      },
    )
    .await?;
  Ok(Json(user))
}

#[derive(Debug, Error)]
enum DeleteUserError {
  #[error("forbidden")]
  Forbidden,
  #[error("not found")]
  NotFound,
  #[error("gone")]
  Gone,
  #[error("internal error")]
  Internal,
}

impl From<eternaltwin_services::user::DeleteUserError> for DeleteUserError {
  fn from(e: eternaltwin_services::user::DeleteUserError) -> Self {
    use eternaltwin_services::user::DeleteUserError::*;
    match e {
      Forbidden => Self::Forbidden,
      NotFound(_) => Self::NotFound,
      Gone(_) => Self::Gone,
      Other(_) => Self::Internal,
      InternalGetLinksFromEtwin(_) => Self::Internal,
      InternalDeleteUser(_) => Self::Internal,
      InternalResolveLinks(_) => Self::Internal,
      InternalDeleteAllLinks(_) => Self::Internal,
      InternalDeleteAllSessions(_) => Self::Internal,
    }
  }
}

impl IntoResponse for DeleteUserError {
  fn into_response(self) -> Response {
    let status = match &self {
      Self::Forbidden => StatusCode::FORBIDDEN,
      Self::NotFound => StatusCode::NOT_FOUND,
      Self::Gone => StatusCode::GONE,
      Self::Internal => StatusCode::INTERNAL_SERVER_ERROR,
    };
    (status, Json(json!({ "error": self.to_string() }))).into_response()
  }
}

async fn delete_user(
  Extension(api): Extension<EternaltwinSystem>,
  acx: Extractor<AuthContext>,
  Path(user_id): Path<UserId>,
) -> Result<Json<CompleteUser>, DeleteUserError> {
  let user = api
    .user
    .delete_user(acx.value(), DeleteUserOptions { r#ref: user_id.into() })
    .await?;
  Ok(Json(user))
}

#[derive(Debug, Error)]
enum EnableUserError {
  #[error("forbidden")]
  Forbidden,
  #[error("internal error")]
  Internal,
}

impl From<eternaltwin_services::user::EnableUserError> for EnableUserError {
  fn from(e: eternaltwin_services::user::EnableUserError) -> Self {
    use eternaltwin_services::user::EnableUserError::*;
    match e {
      Forbidden => Self::Forbidden,
      // NotFound(_) => Self::NotFound,
      InternalEnableUser(_) => Self::Internal,
      ReadOldLinks(_) => Self::Internal,
      RestoreDinoparcCom(_) => Self::Internal,
      RestoreEnDinoparcCom(_) => Self::Internal,
      RestoreHammerfestEs(_) => Self::Internal,
      RestoreHammerfestFr(_) => Self::Internal,
      RestoreHfestNet(_) => Self::Internal,
      RestoreSpDinoparcCom(_) => Self::Internal,
      RestoreTwinoid(_) => Self::Internal,
      ReadCurrentLinks(_) => Self::Internal,
      InternalResolveLinks(_) => Self::Internal,
    }
  }
}

impl IntoResponse for EnableUserError {
  fn into_response(self) -> Response {
    let status = match &self {
      Self::Forbidden => StatusCode::FORBIDDEN,
      Self::Internal => StatusCode::INTERNAL_SERVER_ERROR,
    };
    (status, Json(json!({ "error": self.to_string() }))).into_response()
  }
}

async fn enable_user(
  Extension(api): Extension<EternaltwinSystem>,
  acx: Extractor<AuthContext>,
  Path(user_id): Path<UserId>,
) -> Result<Json<EnableUserOut>, EnableUserError> {
  let out: EnableUserOut = api
    .user
    .enable_user(&acx.value(), &EnableUser { r#ref: user_id })
    .await?;
  Ok(Json(out))
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
#[serde(from = "SerdeLinkableServer", into = "SerdeLinkableServer")]
pub(crate) enum LinkableServer {
  Dinoparc(DinoparcServer),
  Hammerfest(HammerfestServer),
  Twinoid,
}

impl From<SerdeLinkableServer> for LinkableServer {
  fn from(server: SerdeLinkableServer) -> Self {
    match server {
      SerdeLinkableServer::DinoparcCom => Self::Dinoparc(DinoparcServer::DinoparcCom),
      SerdeLinkableServer::EnDinoparcCom => Self::Dinoparc(DinoparcServer::EnDinoparcCom),
      SerdeLinkableServer::SpDinoparcCom => Self::Dinoparc(DinoparcServer::SpDinoparcCom),
      SerdeLinkableServer::HammerfestEs => Self::Hammerfest(HammerfestServer::HammerfestEs),
      SerdeLinkableServer::HammerfestFr => Self::Hammerfest(HammerfestServer::HammerfestFr),
      SerdeLinkableServer::HfestNet => Self::Hammerfest(HammerfestServer::HfestNet),
      SerdeLinkableServer::Twinoid => Self::Twinoid,
    }
  }
}

impl From<LinkableServer> for SerdeLinkableServer {
  fn from(server: LinkableServer) -> Self {
    match server {
      LinkableServer::Dinoparc(DinoparcServer::DinoparcCom) => Self::DinoparcCom,
      LinkableServer::Dinoparc(DinoparcServer::EnDinoparcCom) => Self::EnDinoparcCom,
      LinkableServer::Dinoparc(DinoparcServer::SpDinoparcCom) => Self::SpDinoparcCom,
      LinkableServer::Hammerfest(HammerfestServer::HammerfestEs) => Self::HammerfestEs,
      LinkableServer::Hammerfest(HammerfestServer::HammerfestFr) => Self::HammerfestFr,
      LinkableServer::Hammerfest(HammerfestServer::HfestNet) => Self::HfestNet,
      LinkableServer::Twinoid => Self::Twinoid,
    }
  }
}

declare_new_enum!(
  enum SerdeLinkableServer {
    #[str("dinoparc.com")]
    DinoparcCom,
    #[str("en.dinoparc.com")]
    EnDinoparcCom,
    #[str("sp.dinoparc.com")]
    SpDinoparcCom,
    #[str("hammerfest.fr")]
    HammerfestFr,
    #[str("hfest.net")]
    HfestNet,
    #[str("hammerfest.es")]
    HammerfestEs,
    #[str("twinoid.com")]
    Twinoid,
  }
  pub type ParseError = LinkableServerParseError;
);

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
#[serde(untagged)]
enum SetLinkResult {
  Dinoparc(VersionedLink<ShortDinoparcUser>),
  Hammerfest(VersionedLink<ShortHammerfestUser>),
  Twinoid(VersionedLink<ShortTwinoidUser>),
}

#[derive(Debug, Error)]
enum SetLinkError {
  #[error("bad request")]
  BadRequest(#[from] serde_json::Error),
  #[error("internal error")]
  InternalDinoparc(#[from] LinkToDinoparcError),
  #[error("internal error")]
  InternalHammerfest(#[from] LinkToHammerfestError),
  #[error("internal error")]
  InternalTwinoid(#[from] LinkToTwinoidError),
}

impl IntoResponse for SetLinkError {
  fn into_response(self) -> Response {
    let status = match dbg!(&self) {
      Self::BadRequest(_) => StatusCode::BAD_REQUEST,
      Self::InternalDinoparc(_) => StatusCode::INTERNAL_SERVER_ERROR,
      Self::InternalHammerfest(_) => StatusCode::INTERNAL_SERVER_ERROR,
      Self::InternalTwinoid(_) => StatusCode::INTERNAL_SERVER_ERROR,
    };
    (status, Json(json!({ "error": self.to_string() }))).into_response()
  }
}

async fn set_link(
  Extension(api): Extension<EternaltwinSystem>,
  acx: Extractor<AuthContext>,
  Path((user_id, remote)): Path<(UserId, LinkableServer)>,
  Json(options): Json<JsonValue>,
) -> Result<Json<SetLinkResult>, SetLinkError> {
  let acx = acx.value();
  let result = match remote {
    LinkableServer::Dinoparc(remote) => {
      #[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
      #[serde(tag = "method")]
      pub enum LinkToDinoparcBody {
        Ref { dinoparc_user_id: DinoparcUserId },
      }

      impl LinkToDinoparcBody {
        pub fn into_options(self, user_id: UserId, dinoparc_server: DinoparcServer) -> LinkToDinoparcOptions {
          match self {
            Self::Ref { dinoparc_user_id } => LinkToDinoparcOptions::Ref(LinkToDinoparcWithRefOptions {
              user_id,
              dinoparc_server,
              dinoparc_user_id,
            }),
          }
        }
      }

      let options = serde_json::from_value::<LinkToDinoparcBody>(options)?.into_options(user_id, remote);
      SetLinkResult::Dinoparc(api.user.link_to_dinoparc(acx, options).await?)
    }
    LinkableServer::Hammerfest(remote) => {
      #[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
      #[serde(tag = "method")]
      pub enum LinkToHammerfestBody {
        Ref { hammerfest_user_id: HammerfestUserId },
      }

      impl LinkToHammerfestBody {
        pub fn into_options(self, user_id: UserId, hammerfest_server: HammerfestServer) -> LinkToHammerfestOptions {
          match self {
            Self::Ref { hammerfest_user_id } => LinkToHammerfestOptions::Ref(LinkToHammerfestWithRefOptions {
              user_id,
              hammerfest_server,
              hammerfest_user_id,
            }),
          }
        }
      }

      let options = serde_json::from_value::<LinkToHammerfestBody>(options)?.into_options(user_id, remote);
      SetLinkResult::Hammerfest(api.user.link_to_hammerfest(acx, options).await?)
    }
    LinkableServer::Twinoid => {
      #[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
      #[serde(tag = "method")]
      pub enum LinkToTwinoidBody {
        Ref { twinoid_user_id: TwinoidUserId },
      }

      impl LinkToTwinoidBody {
        pub fn into_options(self, user_id: UserId) -> LinkToTwinoidOptions {
          match self {
            Self::Ref { twinoid_user_id } => LinkToTwinoidOptions::Ref(LinkToTwinoidWithRefOptions {
              user_id,
              twinoid_user_id,
            }),
          }
        }
      }

      let options = serde_json::from_value::<LinkToTwinoidBody>(dbg!(options))?.into_options(user_id);
      SetLinkResult::Twinoid(api.user.link_to_twinoid(acx, dbg!(options)).await?)
    }
  };
  Ok(Json(result))
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
#[serde(untagged)]
enum DeleteLinkResult {
  Dinoparc(VersionedLink<ShortDinoparcUser>),
  Hammerfest(VersionedLink<ShortHammerfestUser>),
  Twinoid(VersionedLink<ShortTwinoidUser>),
}

#[derive(Debug, Error)]
enum DeleteLinkError {
  #[error("bad request")]
  BadRequest(#[from] serde_json::Error),
  #[error("internal error")]
  InternalDinoparc(#[from] UnlinkFromDinoparcError),
  #[error("internal error")]
  InternalHammerfest(#[from] UnlinkFromHammerfestError),
  #[error("internal error")]
  InternalTwinoid(#[from] UnlinkFromTwinoidError),
}

impl IntoResponse for DeleteLinkError {
  fn into_response(self) -> Response {
    let status = match &self {
      Self::BadRequest(_) => StatusCode::BAD_REQUEST,
      Self::InternalDinoparc(_) => StatusCode::INTERNAL_SERVER_ERROR,
      Self::InternalHammerfest(_) => StatusCode::INTERNAL_SERVER_ERROR,
      Self::InternalTwinoid(_) => StatusCode::INTERNAL_SERVER_ERROR,
    };
    (status, Json(json!({ "error": self.to_string() }))).into_response()
  }
}

async fn delete_link(
  Extension(api): Extension<EternaltwinSystem>,
  acx: Extractor<AuthContext>,
  Path((user_id, remote)): Path<(UserId, LinkableServer)>,
  Json(options): Json<JsonValue>,
) -> Result<Json<DeleteLinkResult>, DeleteLinkError> {
  let acx = acx.value();
  let result = match remote {
    LinkableServer::Dinoparc(remote) => {
      let options = serde_json::from_value::<DinoparcUserIdRef>(options)?;
      let options = UnlinkFromDinoparcOptions {
        user_id,
        dinoparc_server: remote,
        dinoparc_user_id: options.id,
      };
      DeleteLinkResult::Dinoparc(api.user.unlink_from_dinoparc(acx, options).await?)
    }
    LinkableServer::Hammerfest(remote) => {
      let options = serde_json::from_value::<HammerfestUserIdRef>(options)?;
      let options = UnlinkFromHammerfestOptions {
        user_id,
        hammerfest_server: remote,
        hammerfest_user_id: options.id,
      };
      DeleteLinkResult::Hammerfest(api.user.unlink_from_hammerfest(acx, options).await?)
    }
    LinkableServer::Twinoid => {
      let options = serde_json::from_value::<TwinoidUserIdRef>(options)?;
      let options = UnlinkFromTwinoidOptions {
        user_id,
        twinoid_user_id: options.id,
      };
      DeleteLinkResult::Twinoid(api.user.unlink_from_twinoid(acx, options).await?)
    }
  };
  Ok(Json(result))
}

#[derive(Debug, Error)]
enum GetUserTosError {
  #[error("not found")]
  NotFound,
  #[error("forbidden")]
  Forbidden,
  #[error("internal error")]
  Internal,
}

impl From<eternaltwin_services::user::GetUserTosError> for GetUserTosError {
  fn from(value: eternaltwin_services::user::GetUserTosError) -> Self {
    use eternaltwin_services::user::GetUserTosError::*;
    match value {
      NotFound(_) => Self::NotFound,
      Forbidden => Self::Forbidden,
      InternalGetUserTos(_) => Self::Internal,
      Other(_) => Self::Internal,
    }
  }
}

impl IntoResponse for GetUserTosError {
  fn into_response(self) -> Response {
    let status = match &self {
      Self::NotFound => StatusCode::NOT_FOUND,
      Self::Forbidden => StatusCode::FORBIDDEN,
      Self::Internal => StatusCode::INTERNAL_SERVER_ERROR,
    };
    (status, Json(json!({ "error": self.to_string() }))).into_response()
  }
}

/// Returns the user's Terms of Services answer
async fn get_tos(
  Extension(api): Extension<EternaltwinSystem>,
  acx: Extractor<AuthContext>,
  Path(user_id): Path<UserId>,
) -> Result<Json<UserWithTos>, GetUserTosError> {
  let options = GetUserTosOptions {
    r#ref: user_id.into(),
    time: None,
  };
  let res = api.user.get_tos(&acx.value(), &options).await?;
  Ok(axum::Json(res))
}

#[derive(Debug, Error)]
enum UpdateTosError {
  #[error("not found")]
  NotFound,
  #[error("already accepted")]
  AlreadyAccepted,
  #[error("forbidden")]
  Forbidden,
  #[error("internal error")]
  Internal,
}

impl From<eternaltwin_services::user::UpdateUserTosError> for UpdateTosError {
  fn from(value: eternaltwin_services::user::UpdateUserTosError) -> Self {
    use eternaltwin_services::user::UpdateUserTosError::*;
    match value {
      NotFound(_) => Self::NotFound,
      Forbidden => Self::Forbidden,
      AlreadyAccepted => Self::AlreadyAccepted,
      InternalUpdateUserTos(_) => Self::Internal,
      Other(_) => Self::Internal,
    }
  }
}

impl IntoResponse for UpdateTosError {
  fn into_response(self) -> Response {
    let status = match &self {
      Self::NotFound => StatusCode::NOT_FOUND,
      Self::Forbidden => StatusCode::FORBIDDEN,
      Self::AlreadyAccepted => StatusCode::CONFLICT,
      Self::Internal => StatusCode::INTERNAL_SERVER_ERROR,
    };
    (status, Json(json!({ "error": self.to_string() }))).into_response()
  }
}

/// Sets the user's Terms of Services answer
async fn create_tos(
  Extension(api): Extension<EternaltwinSystem>,
  acx: Extractor<AuthContext>,
  Path(user_id): Path<UserId>,
) -> Result<(), UpdateTosError> {
  api.user.create_user_tos(&acx.value(), &user_id.into()).await?;
  Ok(())
}

#[cfg(test)]
mod tests {
  use crate::app;
  use crate::clock::RestClock;
  use crate::extract::AuthLogger;
  use crate::test::{RouterExt, create_api};
  use crate::users::LinkableServer;
  use axum::Extension;
  use axum::extract::ConnectInfo;
  use axum::http::StatusCode;
  use eternaltwin_core::auth::store::RegisterWithUsernameOptions;
  use eternaltwin_core::core::Instant;
  use eternaltwin_core::hammerfest::HammerfestServer;
  use eternaltwin_core::link::VersionedLinks;
  use eternaltwin_core::password::Password;
  use eternaltwin_core::patch::SimplePatch;
  use eternaltwin_core::user::{
    User, UserDisplayNameVersion, UserDisplayNameVersions, store::update_user::UpdateUserPatch,
  };
  use eternaltwin_log::NoopLogger;
  use std::net::SocketAddr;
  use std::str::FromStr;
  use std::sync::Arc;

  #[test]
  fn test_deser_linkable_server() {
    assert_eq!(
      LinkableServer::Hammerfest(HammerfestServer::HammerfestFr),
      serde_json::from_str("\"hammerfest.fr\"").expect("hammerfest.fr"),
    );
    assert_eq!(
      LinkableServer::Twinoid,
      serde_json::from_str("\"twinoid.com\"").expect("twinoid.com"),
    );
  }

  #[tokio::test]
  async fn test_update_user_display_name() {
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
    {
      let req = axum::http::Request::builder()
        .method("PUT")
        .uri("/api/v1/clock")
        .header("Content-Type", "application/json")
        .body(axum::body::Body::from(
          serde_json::to_string(&RestClock {
            time: Instant::ymd_hms(2021, 1, 31, 0, 0, 0),
          })
          .unwrap(),
        ))
        .unwrap();

      let res = client.send(req).await;
      let actual_status = res.status();
      assert_eq!(actual_status, StatusCode::OK);
    }
    {
      let req = axum::http::Request::builder()
        .method("PATCH")
        .uri(format!("/api/v1/users/{}", alice.id))
        .header("Content-Type", "application/json")
        .body(axum::body::Body::from(
          serde_json::to_string(&UpdateUserPatch {
            display_name: SimplePatch::Set("Allisson".parse().unwrap()),
            username: SimplePatch::Skip,
            password: SimplePatch::Skip,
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
            value: "Allisson".parse().unwrap(),
          },
        },
        is_administrator: true,
        links: VersionedLinks::default(),
      };
      assert_eq!(actual, expected);
    }
  }
}
