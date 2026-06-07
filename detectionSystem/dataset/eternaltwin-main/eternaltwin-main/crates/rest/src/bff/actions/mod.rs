use axum::Router;
use axum::routing::post;

pub mod link;
pub mod login;
pub mod register;

pub fn router() -> Router<()> {
  Router::new()
    .route("/register", post(register::register))
    .nest("/link", link::router())
    .nest("/login", login::router())
}
