use eternaltwin_core::auth::AuthContext;
use eternaltwin_core::core::UserDot;
use eternaltwin_core::dinoparc::{
  ArchivedDinoparcDinoz, ArchivedDinoparcUser, DinoparcStore, DinoparcStoreRef, DinoparcUserIdRef, EtwinDinoparcDinoz,
  EtwinDinoparcUser, GetDinoparcDinozOptions, GetDinoparcUserOptions,
};
use eternaltwin_core::link::store::{LinkStore, LinkStoreRef};
use eternaltwin_core::link::{EtwinLink, GetLinkOptions, VersionedEtwinLink, VersionedRawLink};
use eternaltwin_core::user::store::get_short_user::GetShortUserOptions;
use eternaltwin_core::user::store::{UserStore, UserStoreRef};
use eternaltwin_core::user::{ShortUser, UserRef};
use std::error::Error;
use std::sync::Arc;

pub struct DinoparcService<TyDinoparcStore, TyLinkStore, TyUserStore>
where
  TyDinoparcStore: DinoparcStoreRef,
  TyLinkStore: LinkStoreRef,
  TyUserStore: UserStoreRef,
{
  dinoparc_store: TyDinoparcStore,
  link_store: TyLinkStore,
  user_store: TyUserStore,
}

pub type DynDinoparcService = DinoparcService<Arc<dyn DinoparcStore>, Arc<dyn LinkStore>, Arc<dyn UserStore>>;

impl<TyDinoparcStore, TyLinkStore, TyUserStore> DinoparcService<TyDinoparcStore, TyLinkStore, TyUserStore>
where
  TyDinoparcStore: DinoparcStoreRef + Clone + 'static,
  TyLinkStore: LinkStoreRef,
  TyUserStore: UserStoreRef,
{
  pub fn new(dinoparc_store: TyDinoparcStore, link_store: TyLinkStore, user_store: TyUserStore) -> Self {
    Self {
      dinoparc_store,
      link_store,
      user_store,
    }
  }

  pub async fn get_user(
    &self,
    _acx: &AuthContext,
    options: &GetDinoparcUserOptions,
  ) -> Result<Option<EtwinDinoparcUser>, Box<dyn Error + Send + Sync + 'static>> {
    let user: Option<ArchivedDinoparcUser> = self.dinoparc_store.dinoparc_store().get_user(options).await?;
    let user: ArchivedDinoparcUser = match user {
      Some(user) => user,
      None => return Ok(None),
    };
    let etwin_link: VersionedRawLink<DinoparcUserIdRef> = {
      let options: GetLinkOptions<DinoparcUserIdRef> = GetLinkOptions {
        remote: DinoparcUserIdRef {
          server: user.server,
          id: user.id,
        },
        time: None,
      };
      self.link_store.link_store().get_link_from_dinoparc(options).await?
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
              time: options.time,
              skip_deleted: false,
            })
            .await?;
          let etwin: ShortUser = self
            .user_store
            .user_store()
            .get_short_user(GetShortUserOptions {
              r#ref: UserRef::Id(l.etwin),
              time: options.time,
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
    let dparc_user = EtwinDinoparcUser {
      server: user.server,
      id: user.id,
      archived_at: user.archived_at,
      username: user.username,
      coins: user.coins,
      dinoz: user.dinoz,
      inventory: user.inventory,
      collection: user.collection,
      etwin: etwin_link,
    };
    Ok(Some(dparc_user))
  }

  pub async fn get_dinoz(
    &self,
    _acx: &AuthContext,
    options: &GetDinoparcDinozOptions,
  ) -> Result<Option<EtwinDinoparcDinoz>, Box<dyn Error + Send + Sync + 'static>> {
    let dinoz: Option<ArchivedDinoparcDinoz> = self.dinoparc_store.dinoparc_store().get_dinoz(options).await?;
    // TODO: Map owner data to include etwin ref
    Ok(dinoz)
  }
}
