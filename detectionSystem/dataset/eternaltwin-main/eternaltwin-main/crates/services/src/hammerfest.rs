use eternaltwin_core::auth::AuthContext;
use eternaltwin_core::core::UserDot;
use eternaltwin_core::hammerfest::store::get_user::GetHammerfestUser;
use eternaltwin_core::hammerfest::{
  HammerfestUser, HammerfestUserIdRef, StoredHammerfestUser,
  store::{HammerfestStore, HammerfestStoreRef},
};
use eternaltwin_core::link::store::{LinkStore, LinkStoreRef};
use eternaltwin_core::link::{EtwinLink, GetLinkOptions, VersionedEtwinLink, VersionedRawLink};
use eternaltwin_core::user::store::get_short_user::GetShortUserOptions;
use eternaltwin_core::user::store::{UserStore, UserStoreRef};
use eternaltwin_core::user::{ShortUser, UserRef};
use std::error::Error;
use std::sync::Arc;

pub struct HammerfestService<TyHammerfestStore, TyLinkStore, TyUserStore>
where
  TyHammerfestStore: HammerfestStoreRef,
  TyLinkStore: LinkStoreRef,
  TyUserStore: UserStoreRef,
{
  hammerfest_store: TyHammerfestStore,
  link_store: TyLinkStore,
  user_store: TyUserStore,
}

pub type DynHammerfestService = HammerfestService<Arc<dyn HammerfestStore>, Arc<dyn LinkStore>, Arc<dyn UserStore>>;

impl<TyHammerfestStore, TyLinkStore, TyUserStore> HammerfestService<TyHammerfestStore, TyLinkStore, TyUserStore>
where
  TyHammerfestStore: HammerfestStoreRef,
  TyLinkStore: LinkStoreRef,
  TyUserStore: UserStoreRef,
{
  pub fn new(hammerfest_store: TyHammerfestStore, link_store: TyLinkStore, user_store: TyUserStore) -> Self {
    Self {
      hammerfest_store,
      link_store,
      user_store,
    }
  }

  pub async fn get_user(
    &self,
    _acx: &AuthContext,
    query: GetHammerfestUser,
  ) -> Result<Option<HammerfestUser>, Box<dyn Error + Send + Sync + 'static>> {
    let query_time = query.time;
    let user: Option<StoredHammerfestUser> = self.hammerfest_store.hammerfest_store().get_user(query).await?;
    let user: StoredHammerfestUser = match user {
      Some(user) => user,
      None => return Ok(None),
    };
    let etwin_link: VersionedRawLink<HammerfestUserIdRef> = {
      let options: GetLinkOptions<HammerfestUserIdRef> = GetLinkOptions {
        remote: HammerfestUserIdRef {
          server: user.server,
          id: user.id,
        },
        time: None,
      };
      self.link_store.link_store().get_link_from_hammerfest(options).await?
    };
    let etwin_link: VersionedEtwinLink = {
      let current = match etwin_link.current {
        None => None,
        Some(l) => {
          let user: ShortUser = self
            .user_store
            .user_store()
            .get_short_user(GetShortUserOptions {
              r#ref: UserRef::Id(l.link.user),
              time: query_time,
              skip_deleted: false,
            })
            .await?;
          let etwin: ShortUser = self
            .user_store
            .user_store()
            .get_short_user(GetShortUserOptions {
              r#ref: UserRef::Id(l.etwin),
              time: query_time,
              skip_deleted: false,
            })
            .await?;
          Some(EtwinLink {
            link: UserDot {
              time: l.link.time,
              user,
            },
            unlink: (),
            etwin,
          })
        }
      };
      VersionedEtwinLink { current, old: vec![] }
    };
    let hf_user = HammerfestUser {
      server: user.server,
      id: user.id,
      username: user.username,
      archived_at: user.archived_at,
      profile: user.profile,
      inventory: user.inventory,
      etwin: etwin_link,
    };
    Ok(Some(hf_user))
  }
}
