use crate::sqlite::SqliteTwinoidStore;
use async_trait::async_trait;
use eternaltwin_core::clock::ClockRef;
use eternaltwin_core::core::Handler;
use eternaltwin_core::oauth::{TwinoidAccessToken, TwinoidRefreshToken};
use eternaltwin_core::twinoid::store::{RawGetRewardsError, RawGetScoresError};
use eternaltwin_core::twinoid::{
  ArchivedTwinoidStatsAndRewards, ArchivedTwinoidUser, EnrichedArchivedTwinoidScores, ShortTwinoidUser, store,
};
use eternaltwin_core::uuid::UuidGeneratorRef;
use eternaltwin_db_schema::force_create_latest_sqlite;
use sqlx::sqlite::{SqliteConnectOptions, SqlitePoolOptions};
use sqlx::{Pool, Sqlite};
use std::sync::Arc;

pub struct MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  inner: SqliteTwinoidStore<TyClock, Arc<Pool<Sqlite>>, TyUuidGenerator>,
}

impl<TyClock, TyUuidGenerator> MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  pub async fn new(clock: TyClock, uuid_generator: TyUuidGenerator) -> Self {
    let database = SqlitePoolOptions::new()
      .max_connections(1)
      .connect_with(SqliteConnectOptions::new())
      .await
      .expect("Creating in-memory sqlite succeeds");

    force_create_latest_sqlite(&database)
      .await
      .expect("db initialization suceeds");

    let database = Arc::new(database);

    Self {
      inner: SqliteTwinoidStore::new(clock, database, uuid_generator).await.unwrap(),
    }
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::GetShortUser> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::GetShortUser) -> Result<ShortTwinoidUser, store::GetShortUserError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::GetTwinoidAccessToken> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(
    &self,
    req: store::GetTwinoidAccessToken,
  ) -> Result<TwinoidAccessToken, store::GetTwinoidAccessTokenError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::GetTwinoidRefreshToken> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(
    &self,
    req: store::GetTwinoidRefreshToken,
  ) -> Result<TwinoidRefreshToken, store::GetTwinoidRefreshTokenError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::GetUser> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::GetUser) -> Result<ArchivedTwinoidUser, store::GetUserError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::GetScores> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::GetScores) -> Result<EnrichedArchivedTwinoidScores, RawGetScoresError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::GetRewards> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::GetRewards) -> Result<ArchivedTwinoidStatsAndRewards, RawGetRewardsError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::TouchTwinoidOauth> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchTwinoidOauth) -> Result<(), store::TouchTwinoidOauthError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::TouchShortUser> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchShortUser) -> Result<(), store::TouchShortUserError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::TouchSite> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchSite) -> Result<(), store::TouchSiteError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::TouchFullUserList> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchFullUserList) -> Result<(), store::TouchFullUserListError> {
    self.inner.handle(req).await
  }
}

#[async_trait]
impl<TyClock, TyUuidGenerator> Handler<store::TouchSafeUserList> for MemTwinoidStore<TyClock, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchSafeUserList) -> Result<(), store::TouchSafeUserListError> {
    self.inner.handle(req).await
  }
}
