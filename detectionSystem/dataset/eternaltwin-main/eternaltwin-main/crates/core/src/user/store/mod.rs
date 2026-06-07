pub mod create_user;
pub mod delete_user;
pub mod enable_user;
pub mod get_short_user;
pub mod get_user;
pub mod get_user_tos;
pub mod get_user_with_password;
pub mod hard_delete_user;
pub mod update_user;
pub mod update_user_tos;
pub mod upsert_seed_user;

use std::ops::Deref;

use async_trait::async_trait;

use crate::{
  core::Handler,
  user::{
    CompleteSimpleUser, ShortUser,
    store::{
      create_user::{CreateUserError, CreateUserOptions},
      delete_user::{DeleteUser, DeleteUserError},
      enable_user::{EnableUser, EnableUserError, EnableUserSummary},
      get_short_user::{GetShortUserError, GetShortUserOptions},
      get_user::{GetUserError, GetUserOptions, GetUserResult},
      get_user_tos::{GetUserTos, GetUserTosError, UserWithTos},
      get_user_with_password::{GetUserWithPassword, GetUserWithPasswordError, UserWithPassword},
      hard_delete_user::{HardDeleteUser, HardDeleteUserError},
      update_user::{UpdateUserError, UpdateUserOptions},
      update_user_tos::{UpdateUserTosError, UpdateUserTosOptions},
      upsert_seed_user::{UpsertSeedUserError, UpsertSeedUserOptions},
    },
  },
};

#[async_trait]
pub trait UserStore:
  Send
  + Sync
  + Handler<CreateUserOptions>
  + Handler<UpsertSeedUserOptions>
  + Handler<GetUserOptions>
  + Handler<GetShortUserOptions>
  + Handler<GetUserWithPassword>
  + Handler<GetUserTos>
  + Handler<UpdateUserOptions>
  + Handler<UpdateUserTosOptions>
  + Handler<DeleteUser>
  + Handler<HardDeleteUser>
  + Handler<EnableUser>
{
  async fn create_user(&self, cmd: CreateUserOptions) -> Result<CompleteSimpleUser, CreateUserError> {
    Handler::<CreateUserOptions>::handle(self, cmd).await
  }

  async fn upsert_seed_user(&self, cmd: UpsertSeedUserOptions) -> Result<CompleteSimpleUser, UpsertSeedUserError> {
    Handler::<UpsertSeedUserOptions>::handle(self, cmd).await
  }

  async fn get_user(&self, query: GetUserOptions) -> Result<GetUserResult, GetUserError> {
    Handler::<GetUserOptions>::handle(self, query).await
  }

  async fn get_short_user(&self, query: GetShortUserOptions) -> Result<ShortUser, GetShortUserError> {
    Handler::<GetShortUserOptions>::handle(self, query).await
  }

  async fn get_user_with_password(
    &self,
    query: GetUserWithPassword,
  ) -> Result<UserWithPassword, GetUserWithPasswordError> {
    Handler::<GetUserWithPassword>::handle(self, query).await
  }

  async fn get_user_tos(&self, query: GetUserTos) -> Result<UserWithTos, GetUserTosError> {
    Handler::<GetUserTos>::handle(self, query).await
  }

  async fn update_user(&self, cmd: UpdateUserOptions) -> Result<CompleteSimpleUser, UpdateUserError> {
    Handler::<UpdateUserOptions>::handle(self, cmd).await
  }

  async fn update_user_tos(&self, cmd: UpdateUserTosOptions) -> Result<(), UpdateUserTosError> {
    Handler::<UpdateUserTosOptions>::handle(self, cmd).await
  }

  async fn delete_user(&self, cmd: DeleteUser) -> Result<CompleteSimpleUser, DeleteUserError> {
    Handler::<DeleteUser>::handle(self, cmd).await
  }

  async fn hard_delete_user(&self, cmd: HardDeleteUser) -> Result<(), HardDeleteUserError> {
    Handler::<HardDeleteUser>::handle(self, cmd).await
  }

  async fn enable_user(&self, cmd: EnableUser) -> Result<EnableUserSummary, EnableUserError> {
    Handler::<EnableUser>::handle(self, cmd).await
  }
}

impl<T> UserStore for T where
  T: Send
    + Sync
    + Handler<CreateUserOptions>
    + Handler<UpsertSeedUserOptions>
    + Handler<GetUserOptions>
    + Handler<GetShortUserOptions>
    + Handler<GetUserWithPassword>
    + Handler<GetUserTos>
    + Handler<UpdateUserOptions>
    + Handler<UpdateUserTosOptions>
    + Handler<DeleteUser>
    + Handler<HardDeleteUser>
    + Handler<EnableUser>
{
}

/// Like [`Deref`], but the target has the bound [`UserStore`]
pub trait UserStoreRef: Send + Sync {
  type UserStore: UserStore + ?Sized;

  fn user_store(&self) -> &Self::UserStore;
}

impl<TyRef> UserStoreRef for TyRef
where
  TyRef: Deref + Send + Sync,
  TyRef::Target: UserStore,
{
  type UserStore = TyRef::Target;

  fn user_store(&self) -> &Self::UserStore {
    self.deref()
  }
}
