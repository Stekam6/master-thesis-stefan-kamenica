pub mod get_active_session;
pub mod get_short_user;
pub mod get_user;
pub mod touch_evni_user;
pub mod touch_godchildren;
pub mod touch_inventory;
pub mod touch_profile;
pub mod touch_session;
pub mod touch_shop;
pub mod touch_short_user;
pub mod touch_theme_page;
pub mod touch_thread_page;

use std::ops::Deref;

use async_trait::async_trait;

use crate::{
  core::Handler,
  hammerfest::{
    HammerfestSession, ShortHammerfestUser, StoredHammerfestUser,
    store::{
      get_active_session::{GetHammerfestActiveSession, GetHammerfestActiveSessionError},
      get_short_user::{GetHammerfestShortUser, GetHammerfestShortUserError},
      get_user::{GetHammerfestUser, GetHammerfestUserError},
      touch_evni_user::{TouchHammerfestEvniUser, TouchHammerfestEvniUserError},
      touch_godchildren::{TouchHammerfestGodchildren, TouchHammerfestGodchildrenError},
      touch_inventory::{TouchHammerfestInventory, TouchHammerfestInventoryError},
      touch_profile::{TouchHammerfestProfile, TouchHammerfestProfileError},
      touch_session::{TouchHammerfestSession, TouchHammerfestSessionError},
      touch_shop::{TouchHammerfestShop, TouchHammerfestShopError},
      touch_short_user::{TouchHammerfestShortUserError, TouchShortHammerfestUser},
      touch_theme_page::{TouchHammerfestForumThemePage, TouchHammerfestForumThemePageError},
      touch_thread_page::{TouchHammerfestForumThreadPage, TouchHammerfestForumThreadPageError},
    },
  },
};

// #[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
// #[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
// pub struct GetHammerfestUserOptions {
//   pub server: HammerfestServer,
//   pub id: HammerfestUserId,
//   pub time: Option<Instant>,
// }

#[async_trait]
pub trait HammerfestStore:
  Send
  + Sync
  + Handler<GetHammerfestShortUser>
  + Handler<GetHammerfestUser>
  + Handler<GetHammerfestActiveSession>
  + Handler<TouchHammerfestSession>
  + Handler<TouchShortHammerfestUser>
  + Handler<TouchHammerfestEvniUser>
  + Handler<TouchHammerfestShop>
  + Handler<TouchHammerfestProfile>
  + Handler<TouchHammerfestInventory>
  + Handler<TouchHammerfestGodchildren>
  + Handler<TouchHammerfestForumThemePage>
  + Handler<TouchHammerfestForumThreadPage>
{
  async fn get_short_user(
    &self,
    query: GetHammerfestShortUser,
  ) -> Result<ShortHammerfestUser, GetHammerfestShortUserError> {
    Handler::<GetHammerfestShortUser>::handle(self, query).await
  }
  async fn get_user(&self, query: GetHammerfestUser) -> Result<Option<StoredHammerfestUser>, GetHammerfestUserError> {
    Handler::<GetHammerfestUser>::handle(self, query).await
  }
  async fn get_active_session(
    &self,
    query: GetHammerfestActiveSession,
  ) -> Result<HammerfestSession, GetHammerfestActiveSessionError> {
    Handler::<GetHammerfestActiveSession>::handle(self, query).await
  }
  async fn touch_session(&self, cmd: TouchHammerfestSession) -> Result<(), TouchHammerfestSessionError> {
    Handler::<TouchHammerfestSession>::handle(self, cmd).await
  }
  async fn touch_short_user(
    &self,
    cmd: TouchShortHammerfestUser,
  ) -> Result<StoredHammerfestUser, TouchHammerfestShortUserError> {
    Handler::<TouchShortHammerfestUser>::handle(self, cmd).await
  }
  async fn touch_evni_user(&self, cmd: TouchHammerfestEvniUser) -> Result<(), TouchHammerfestEvniUserError> {
    Handler::<TouchHammerfestEvniUser>::handle(self, cmd).await
  }
  async fn touch_shop(&self, cmd: TouchHammerfestShop) -> Result<(), TouchHammerfestShopError> {
    Handler::<TouchHammerfestShop>::handle(self, cmd).await
  }
  async fn touch_profile(&self, cmd: TouchHammerfestProfile) -> Result<(), TouchHammerfestProfileError> {
    Handler::<TouchHammerfestProfile>::handle(self, cmd).await
  }
  async fn touch_inventory(&self, cmd: TouchHammerfestInventory) -> Result<(), TouchHammerfestInventoryError> {
    Handler::<TouchHammerfestInventory>::handle(self, cmd).await
  }
  async fn touch_godchildren(&self, cmd: TouchHammerfestGodchildren) -> Result<(), TouchHammerfestGodchildrenError> {
    Handler::<TouchHammerfestGodchildren>::handle(self, cmd).await
  }
  async fn touch_theme_page(
    &self,
    cmd: TouchHammerfestForumThemePage,
  ) -> Result<(), TouchHammerfestForumThemePageError> {
    Handler::<TouchHammerfestForumThemePage>::handle(self, cmd).await
  }
  async fn touch_thread_page(
    &self,
    cmd: TouchHammerfestForumThreadPage,
  ) -> Result<(), TouchHammerfestForumThreadPageError> {
    Handler::<TouchHammerfestForumThreadPage>::handle(self, cmd).await
  }
}

impl<T> HammerfestStore for T where
  T: Send
    + Sync
    + Handler<GetHammerfestShortUser>
    + Handler<GetHammerfestUser>
    + Handler<GetHammerfestActiveSession>
    + Handler<TouchHammerfestSession>
    + Handler<TouchShortHammerfestUser>
    + Handler<TouchHammerfestEvniUser>
    + Handler<TouchHammerfestShop>
    + Handler<TouchHammerfestProfile>
    + Handler<TouchHammerfestInventory>
    + Handler<TouchHammerfestGodchildren>
    + Handler<TouchHammerfestForumThemePage>
    + Handler<TouchHammerfestForumThreadPage>
{
}

/// Like [`Deref`], but the target has the bound [`UserStore`]
pub trait HammerfestStoreRef: Send + Sync {
  type HammerfestStore: HammerfestStore + ?Sized;

  fn hammerfest_store(&self) -> &Self::HammerfestStore;
}

impl<TyRef> HammerfestStoreRef for TyRef
where
  TyRef: Deref + Send + Sync,
  TyRef::Target: HammerfestStore,
{
  type HammerfestStore = TyRef::Target;

  fn hammerfest_store(&self) -> &Self::HammerfestStore {
    self.deref()
  }
}
