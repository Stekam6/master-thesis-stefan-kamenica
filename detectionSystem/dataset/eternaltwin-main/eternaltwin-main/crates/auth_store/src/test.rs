use eternaltwin_core::api::SyncRef;
use eternaltwin_core::auth::store::create_session::CreateSession;
use eternaltwin_core::auth::store::{AuthStore, AuthStoreRef, RawSession};
use eternaltwin_core::clock::{Clock, VirtualClock};
use eternaltwin_core::core::{Duration, FinitePeriod, Instant};
use eternaltwin_core::user::store::{UserStore, UserStoreRef, create_user::CreateUserOptions};

#[macro_export]
macro_rules! test_dinoparc_store {
  ($(#[$meta:meta])* || $api:expr) => {
    register_test!($(#[$meta])*, $api, test_create_session);
  };
}

macro_rules! register_test {
  ($(#[$meta:meta])*, $api:expr, $test_name:ident) => {
    #[tokio::test]
    $(#[$meta])*
    async fn $test_name() {
      crate::test::$test_name($api).await;
    }
  };
}

pub(crate) struct TestApi<TyAuthStore, TyClock, TyUserStore>
where
  TyAuthStore: AuthStoreRef,
  TyClock: SyncRef<VirtualClock>,
  TyUserStore: UserStoreRef,
{
  pub(crate) auth_store: TyAuthStore,
  pub(crate) clock: TyClock,
  pub(crate) user_store: TyUserStore,
}

pub(crate) async fn test_create_session<TyAuthStore, TyClock, TyUserStore>(
  api: TestApi<TyAuthStore, TyClock, TyUserStore>,
) where
  TyAuthStore: AuthStoreRef,
  TyClock: SyncRef<VirtualClock>,
  TyUserStore: UserStoreRef,
{
  let now = api.clock.advance_to(Instant::ymd_hms(2021, 1, 1, 0, 0, 0));
  let user = api
    .user_store
    .user_store()
    .create_user(CreateUserOptions {
      display_name: "Alice".parse().unwrap(),
      username: Some("alice".parse().unwrap()),
      email: None,
      password: None,
      now,
    })
    .await
    .unwrap();

  api.clock.advance_by(Duration::from_seconds(1));
  let now = api.clock.now();

  let actual = api
    .auth_store
    .auth_store()
    .create_session(CreateSession {
      now,
      user: user.id.into(),
      duration: Duration::from_days(30),
      ip: None,
    })
    .await
    .unwrap();
  let expected = RawSession {
    id: actual.id,
    user: user.id.into(),
    period: FinitePeriod::new(
      Instant::ymd_hms(2021, 1, 1, 0, 0, 1),
      Instant::ymd_hms(2021, 1, 31, 0, 0, 1),
    ),
    creation_ip: None,
    atime: Instant::ymd_hms(2021, 1, 1, 0, 0, 1),
  };
  assert_eq!(actual, expected);
}
