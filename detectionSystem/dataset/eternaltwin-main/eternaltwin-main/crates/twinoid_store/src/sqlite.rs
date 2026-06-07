use std::{
  collections::{BTreeMap, BTreeSet, HashSet},
  str::FromStr,
};

use async_trait::async_trait;
use eternaltwin_constants::twinoid::{ACHIEVEMENTS, RESTRICTED_SITES, SITES, STATS};
use eternaltwin_core::twinoid::{
  ArchivedTwinoidRewards, ArchivedTwinoidStats, ArchivedTwinoidStatsAndRewards, EnrichedArchivedTwinoidScores,
};
use eternaltwin_core::twinoid::{
  EnrichedArchivedTwinoidScore, EnrichedTwinoidSiteRef, SiteLanguage,
  store::{RawGetRewardsError, RawGetScoresError},
};
use eternaltwin_core::{
  api::SyncRef,
  clock::{Clock, ClockRef},
  core::{Date, Handler, HtmlFragment, Instant, LocaleId, PeriodLower},
  oauth::{RfcOauthAccessTokenKey, RfcOauthRefreshTokenKey, TwinoidAccessToken, TwinoidRefreshToken},
  temporal::{ForeignRetrieved, ForeignSnapshot, LatestTemporal},
  twinoid::{
    ArchivedTwinoidUser, FullSite, ShortTwinoidSite, ShortTwinoidUser, TwinoidLink, TwinoidLinkUser, TwinoidLocale,
    TwinoidSiteHost, TwinoidSiteId, TwinoidSiteIdRef, TwinoidSiteUserId, TwinoidSiteUserIdRef, TwinoidUserDisplayName,
    TwinoidUserId, TwinoidUserIdRef,
    api::{Contact, Like, Missing, SiteIcon, TwinoidGender, UrlRef, UserOldName},
    client::{AchievementMetadata, FullAchievement, FullSiteInfo, FullSiteUser, FullStat, StatMetadata},
    store::{self, MissingUserRelations},
  },
  types::WeakError,
  uuid::{UuidGenerator, UuidGeneratorRef},
};
use eternaltwin_core::{
  twinoid::api::{Restrict, Site, User},
  types::DisplayErrorChain,
};
use sqlx::{Pool, Sqlite, Transaction, types::Uuid};
use url::Url;

pub struct SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  clock: TyClock,
  database: TyDatabase,
  uuid_generator: TyUuidGenerator,
}

impl<TyClock, TyDatabase, TyUuidGenerator> SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  pub async fn new(clock: TyClock, database: TyDatabase, uuid_generator: TyUuidGenerator) -> Result<Self, WeakError> {
    let mut tx = database.begin().await.map_err(WeakError::wrap)?;
    let now = clock.clock().now();
    populate_twinoid(&mut tx, now).await?;
    tx.commit().await.map_err(WeakError::wrap)?;
    Ok(Self {
      clock,
      database,
      uuid_generator,
    })
  }
}

pub async fn populate_twinoid(tx: &mut Transaction<'_, Sqlite>, now: Instant) -> Result<(), WeakError> {
  populate_twinoid_sites(tx, now).await?;
  populate_twinoid_stats(tx, now).await?;
  populate_twinoid_achievements(tx, now).await?;
  Ok(())
}

pub async fn populate_twinoid_sites(tx: &mut Transaction<'_, Sqlite>, now: Instant) -> Result<(), WeakError> {
  let allowed_sites = SITES
    .iter()
    .map(eternaltwin_constants::twinoid::ConstFullSite::into_full_site);
  let restricted_sites = RESTRICTED_SITES.into_iter().map(|id: TwinoidSiteId| -> FullSite {
    Site {
      id,
      name: Restrict::Deny,
      host: Restrict::Deny,
      icon: Restrict::Deny,
      lang: Restrict::Deny,
      like: Restrict::Deny,
      infos: Restrict::Deny,
      me: Missing,
      status: Restrict::Deny,
    }
  });

  for site in allowed_sites.chain(restricted_sites) {
    touch_site(tx, now, site).await?;
  }

  Ok(())
}

pub async fn populate_twinoid_stats(tx: &mut Transaction<'_, Sqlite>, now: Instant) -> Result<(), WeakError> {
  for stat in &STATS {
    let (site, stat) = stat.into_stat_metadata();
    touch_stat(tx, now, site, &stat).await.map_err(|e| {
      WeakError::new(format!(
        "failed to touch stat {:?}: {}",
        (site, stat.id),
        DisplayErrorChain(&e)
      ))
    })?;
  }
  Ok(())
}

pub async fn populate_twinoid_achievements(tx: &mut Transaction<'_, Sqlite>, now: Instant) -> Result<(), WeakError> {
  for achievement in &ACHIEVEMENTS {
    let (site, achievement) = achievement.into_achievement_metadata();
    touch_achievement(tx, now, site, &achievement).await.map_err(|e| {
      WeakError::new(format!(
        "failed to touch achievement {:?}: {}",
        (site, achievement.id),
        DisplayErrorChain(&e)
      ))
    })?;
  }
  Ok(())
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::GetShortUser>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::GetShortUser) -> Result<ShortTwinoidUser, store::GetShortUserError> {
    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      twinoid_user_id: u32,
      display_name: Option<TwinoidUserDisplayName>,
    }

    // language=SQLite
    let row: Option<Row> = sqlx::query_as::<Sqlite, Row>(
      r"
        SELECT tu.twinoid_user_id, tudnh.display_name
        FROM twinoid_user tu
          LEFT OUTER JOIN twinoid_user_display_name_history tudnh USING (twinoid_user_id)
        WHERE tu.twinoid_user_id = ?
          AND (json_extract(tudnh.period, '$.end') IS NULL
            OR (json_extract(tudnh.period, '$.start') > ?) AND json_extract(tudnh.period, '$.end') IS NULL)
      ",
    )
    .bind(req.user.id.get())
    .bind(req.time)
    .fetch_optional(&*self.database)
    .await
    .map_err(WeakError::wrap)?;

    let row = row.ok_or(store::GetShortUserError::NotFound)?;

    Ok(ShortTwinoidUser {
      id: TwinoidUserId::new(row.twinoid_user_id).map_err(WeakError::wrap)?,
      display_name: row
        .display_name
        .unwrap_or_else(|| TwinoidUserDisplayName::from_str("tidNameError").unwrap()),
    })
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::GetTwinoidAccessToken>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(
    &self,
    query: store::GetTwinoidAccessToken,
  ) -> Result<TwinoidAccessToken, store::GetTwinoidAccessTokenError> {
    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      twinoid_user_id: u32,
      ctime: Instant,
      atime: Instant,
      expired_at: Instant,
      key: Vec<u8>,
    }

    // language=SQLite
    let row: Option<Row> = sqlx::query_as::<Sqlite, Row>(
      r#"
      SELECT twinoid_user_id, expired_at,
        json_extract(period, '$.start') AS ctime,
        trim(retrieved_at -> (json_array_length(retrieved_at) - 1), '"') AS atime,
        twinoid_access_token AS key
      FROM twinoid_access_token
      WHERE json_extract(period, '$.start') > ?
          AND ? < expired_at
          AND twinoid_user_id = COALESCE(?, twinoid_user_id);
      "#,
    )
    .bind(query.time)
    .bind(query.time)
    .bind(query.twinoid_user.map(|u| u.id.get()))
    .fetch_optional(&*self.database)
    .await
    .map_err(|e| store::GetTwinoidAccessTokenError::Other(WeakError::wrap(e)))?;

    let row = row.ok_or(store::GetTwinoidAccessTokenError::NotFound)?;

    Ok(TwinoidAccessToken {
      key: RfcOauthAccessTokenKey::from_str(&String::from_utf8_lossy(&row.key)).map_err(WeakError::wrap)?,
      created_at: row.ctime,
      accessed_at: row.atime,
      expires_at: row.expired_at,
      twinoid_user_id: TwinoidUserId::new(row.twinoid_user_id).unwrap(),
    })
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::GetTwinoidRefreshToken>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(
    &self,
    query: store::GetTwinoidRefreshToken,
  ) -> Result<TwinoidRefreshToken, store::GetTwinoidRefreshTokenError> {
    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      twinoid_user_id: u32,
      ctime: Instant,
      atime: Instant,
      key: Vec<u8>,
    }

    // language=SQLite
    let row: Option<Row> = sqlx::query_as::<Sqlite, Row>(
      r#"
      SELECT twinoid_user_id,
        json_extract(period, '$.start') AS ctime,
        trim(retrieved_at -> (json_array_length(retrieved_at) - 1), '"') AS atime,
        twinoid_refresh_token AS key
      FROM twinoid_refresh_token
      WHERE json_extract(period, '$.start') > ?
          AND twinoid_user_id = COALESCE(?, twinoid_user_id);
      "#,
    )
    .bind(query.time)
    .bind(query.twinoid_user.map(|u| u.id.get()))
    .fetch_optional(&*self.database)
    .await
    .map_err(|e| store::GetTwinoidRefreshTokenError::Other(WeakError::wrap(e)))?;

    let row = row.ok_or(store::GetTwinoidRefreshTokenError::NotFound)?;

    Ok(TwinoidRefreshToken {
      key: RfcOauthRefreshTokenKey::from_str(&String::from_utf8_lossy(&row.key)).map_err(WeakError::wrap)?,
      created_at: row.ctime,
      accessed_at: row.atime,
      twinoid_user_id: TwinoidUserId::new(row.twinoid_user_id).unwrap(),
    })
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::GetUser>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: store::GetUser) -> Result<ArchivedTwinoidUser, store::GetUserError> {
    let mut tx = self.database.begin().await.map_err(WeakError::wrap)?;

    #[derive(Debug, sqlx::FromRow)]
    struct UserRow {
      twinoid_user_id: u32,
      retrieved_at: Instant,
      display_name: Option<TwinoidUserDisplayName>,
    }

    #[derive(Debug, sqlx::FromRow)]
    struct LinkRow {
      twinoid_site_id: u32,
      host: Option<TwinoidSiteHost>,
      twinoid_site_user_id: Option<u32>,
      link_period: Instant,
      link_retrieved_latest: Instant,
    }

    let user_row: UserRow = {
      // language=SQLite
      let row: Option<UserRow> = sqlx::query_as::<Sqlite, UserRow>(
        r"
        SELECT tu.twinoid_user_id, tudnh.display_name, tu.retrieved_at
        FROM twinoid_user tu
          LEFT OUTER JOIN twinoid_user_display_name_history tudnh USING (twinoid_user_id)
        WHERE tu.twinoid_user_id = ?
          AND (
            json_extract(tudnh.period, '$.end') IS NULL
            OR (json_extract(tudnh.period, '$.start') > ? AND json_extract(tudnh.period, '$.end') < ?)
          );
        ",
      )
      .bind(query.user.id.get())
      .bind(query.time)
      .bind(query.time)
      .fetch_optional(&mut *tx)
      .await
      .map_err(WeakError::wrap)?;

      row.ok_or(store::GetUserError::NotFound)?
    };

    // language=SQLite
    let rows: Vec<LinkRow> = sqlx::query_as::<Sqlite, LinkRow>(
      r#"
      SELECT tsul.twinoid_site_id, tsh.host, tsul.twinoid_site_user_id,
        json_extract(tsul.period, '$.start') AS link_period,
        trim(tsul.retrieved_at -> (json_array_length(tsul.retrieved_at) - 1), '"') AS link_retrieved_latest
      FROM twinoid_site_user_link tsul
        LEFT OUTER JOIN twinoid_site_history tsh USING (twinoid_site_id)
      WHERE tsul.twinoid_user_id = ?
        AND json_extract(tsul.period, '$.start') > ?
        AND json_extract(tsh.period, '$.start') > ?
      "#,
    )
    .bind(query.user.id.get())
    .bind(query.time)
    .bind(query.time)
    .fetch_all(&mut *tx)
    .await
    .map_err(WeakError::wrap)?;

    let mut links: Vec<TwinoidLink> = Vec::new();
    for row in rows {
      let user = row.twinoid_site_user_id.map(|id| TwinoidLinkUser {
        id: TwinoidSiteUserId::new(id).unwrap(),
      });
      let user = to_latest_temporal(row.link_period, row.link_retrieved_latest, user);
      links.push(TwinoidLink {
        site: ShortTwinoidSite {
          id: TwinoidSiteId::new(row.twinoid_site_id).unwrap(),
          host: row.host,
        },
        user,
      })
    }

    tx.commit().await.map_err(WeakError::wrap)?;

    Ok(ArchivedTwinoidUser {
      id: TwinoidUserId::new(user_row.twinoid_user_id).map_err(WeakError::wrap)?,
      archived_at: user_row.retrieved_at,
      display_name: user_row
        .display_name
        .unwrap_or_else(|| TwinoidUserDisplayName::from_str("tidNameError").unwrap()),
      links,
    })
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::GetScores>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: store::GetScores) -> Result<EnrichedArchivedTwinoidScores, RawGetScoresError> {
    let mut tx = self.database.begin().await.map_err(RawGetScoresError::other)?;
    let result = get_scores(&mut tx, &query).await;
    tx.commit().await.map_err(RawGetScoresError::other)?;
    result
  }
}

async fn get_scores(
  tx: &mut Transaction<'_, Sqlite>,
  query: &store::GetScores,
) -> Result<EnrichedArchivedTwinoidScores, RawGetScoresError> {
  #[derive(Debug, sqlx::FromRow)]
  struct ArchivedTwinoidScoreRow {
    pub twinoid_site_id: u32,
    pub npoints: f64,
    pub locale: TwinoidLocale,
    pub description: String,
    pub tid: String,
  }

  let rows: Vec<ArchivedTwinoidScoreRow> = sqlx::query_as::<_, ArchivedTwinoidScoreRow>(
    r"
      SELECT tsuh.twinoid_site_id, tsuh.npoints, tsi.locale, tsi.description, tsi.tid
      FROM twinoid_site_user_link tsul
        LEFT OUTER JOIN twinoid_site_user_history tsuh ON tsuh.twinoid_site_user_id = tsul.twinoid_site_user_id
        LEFT OUTER JOIN twinoid_site_info tsi ON tsi.twinoid_site_id = tsuh.twinoid_site_id
      WHERE tsul.twinoid_user_id = $1::u32
        AND tsul.twinoid_site_id = tsuh.twinoid_site_id
        AND tsuh.npoints IS NOT NULL
        AND tsi.locale IS NOT NULL
        AND tsi.description IS NOT NULL
        AND tsi.tid IS NOT NULL",
  )
  .bind(query.user.id.get())
  .fetch_all(&mut **tx)
  .await
  .map_err(RawGetScoresError::other)?;

  // Grouper par site_id pour aggreger les langues
  let mut site_map: std::collections::HashMap<u32, (f64, String, Vec<SiteLanguage>)> = std::collections::HashMap::new();

  for row in rows {
    let language = SiteLanguage {
      locale: row.locale.to_string(),
      description: row.description,
    };

    site_map
      .entry(row.twinoid_site_id)
      .and_modify(|(_, _, langs)| langs.push(language.clone()))
      .or_insert((row.npoints, row.tid, vec![language]));
  }

  let scores: Vec<EnrichedArchivedTwinoidScore> = site_map
    .into_iter()
    .map(|(site_id, (points, name, languages))| EnrichedArchivedTwinoidScore {
      site: EnrichedTwinoidSiteRef {
        id: TwinoidSiteId::new(site_id).expect("Valid TwinoidSiteId from database"),
        name,
        lang: languages,
      },
      points,
    })
    .collect();

  Ok(EnrichedArchivedTwinoidScores { scores })
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::GetRewards>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, query: store::GetRewards) -> Result<ArchivedTwinoidStatsAndRewards, RawGetRewardsError> {
    let mut tx = self.database.begin().await.map_err(RawGetRewardsError::other)?;
    let rewards = get_rewards(&mut tx, &query).await;
    let stats = get_stats(&mut tx, &query).await;
    tx.commit().await.map_err(RawGetRewardsError::other)?;
    Ok(ArchivedTwinoidStatsAndRewards {
      rewards: rewards?,
      stats: stats?,
    })
  }
}

async fn get_rewards(
  tx: &mut Transaction<'_, Sqlite>,
  query: &store::GetRewards,
) -> Result<Vec<ArchivedTwinoidRewards>, RawGetRewardsError> {
  #[derive(Debug, sqlx::FromRow)]
  struct ArchivedTwinoidRewardsRow {
    pub twinoid_achievement_key: String,
    pub npoints: f64,
  }

  let rows: Vec<ArchivedTwinoidRewardsRow> = sqlx::query_as::<Sqlite, ArchivedTwinoidRewardsRow>(
    r"
    SELECT tuasi.twinoid_achievement_key, ta.npoints
    FROM twinoid_site_user_link tsul
      INNER JOIN twinoid_site_user_history tsuh USING (twinoid_site_id, twinoid_site_user_id)
      INNER JOIN twinoid_user_achievement_set_item tuasi ON tuasi.twinoid_user_achievement_set_id = tsuh.achievements
      INNER JOIN twinoid_achievement ta USING (twinoid_achievement_key)
    WHERE tsul.twinoid_user_id = ?
      AND tsul.twinoid_site_id = ?",
  )
  .bind(query.user.id.get())
  .bind(query.site.id.get())
  .fetch_all(&mut **tx)
  .await
  .map_err(RawGetRewardsError::other)?;

  let response: Vec<ArchivedTwinoidRewards> = rows
    .iter()
    .map(|row| ArchivedTwinoidRewards {
      achievement_key: row.twinoid_achievement_key.clone(),
      points: row.npoints,
    })
    .collect();

  Ok(response)
}

async fn get_stats(
  tx: &mut Transaction<'_, Sqlite>,
  query: &store::GetRewards,
) -> Result<Vec<ArchivedTwinoidStats>, RawGetRewardsError> {
  #[derive(Debug, sqlx::FromRow)]
  struct ArchivedTwinoidStatsRow {
    pub twinoid_stat_key: String,
    pub score: i32,
    pub rare: i32,
  }

  let rows: Vec<ArchivedTwinoidStatsRow> = sqlx::query_as::<Sqlite, ArchivedTwinoidStatsRow>(
    r"
    SELECT tusmi.twinoid_stat_key, tusmi.score, ts.rare
    FROM twinoid_site_user_link tsul
      INNER JOIN twinoid_site_user_history tsuh USING (twinoid_site_id, twinoid_site_user_id)
      INNER JOIN twinoid_user_stat_map_item tusmi ON tusmi.twinoid_user_stat_map_id = tsuh.stats
      INNER JOIN twinoid_stat ts ON ts.twinoid_site_id = tsuh.twinoid_site_id AND ts.twinoid_stat_key = tusmi.twinoid_stat_key
    WHERE tsul.twinoid_user_id = ?
      AND tsul.twinoid_site_id = ?",
  )
    .bind(query.user.id.get())
    .bind(query.site.id.get())
    .fetch_all(&mut **tx)
    .await
    .map_err(RawGetRewardsError::other)?;

  let response: Vec<ArchivedTwinoidStats> = rows
    .iter()
    .map(|row| ArchivedTwinoidStats {
      stat_key: row.twinoid_stat_key.clone(),
      score: row.score,
      rarity: row.rare,
    })
    .collect();

  Ok(response)
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::TouchTwinoidOauth>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, cmd: store::TouchTwinoidOauth) -> Result<(), store::TouchTwinoidOauthError> {
    let mut tx = self.database.begin().await.map_err(WeakError::wrap)?;
    let now = self.clock.clock().now();

    touch_user_id(&mut tx, now, cmd.twinoid_user.id)
      .await
      .map_err(WeakError::wrap)?;

    let access_token = TwinoidAccessToken {
      key: cmd.access_token,
      created_at: now,
      accessed_at: now,
      expires_at: now,
      twinoid_user_id: cmd.twinoid_user.id,
    };

    touch_twinoid_access_token(&mut tx, now, &access_token).await?;

    if let Some(refresh_token) = cmd.refresh_token {
      let refresh_token = TwinoidRefreshToken {
        key: refresh_token,
        created_at: now,
        accessed_at: now,
        twinoid_user_id: cmd.twinoid_user.id,
      };
      touch_twinoid_refresh_token(&mut tx, now, &refresh_token).await?;
    }

    tx.commit().await.map_err(WeakError::wrap)?;

    Ok(())
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::TouchShortUser>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchShortUser) -> Result<(), store::TouchShortUserError> {
    let now = self.clock.clock().now();
    let mut tx = self.database.begin().await.map_err(WeakError::wrap)?;

    touch_user_id(&mut tx, now, req.user.id).await?;
    touch_user_display_name(&mut tx, now, req.user.id, &req.user.display_name).await?;

    tx.commit().await.map_err(WeakError::wrap)?;

    Ok(())
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::TouchSite>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchSite) -> Result<(), store::TouchSiteError> {
    let now = self.clock.clock().now();
    let mut tx = self.database.begin().await.map_err(WeakError::wrap)?;

    touch_site(&mut tx, now, req.site).await?;

    tx.commit().await.map_err(WeakError::wrap)?;

    Ok(())
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::TouchFullUserList>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchFullUserList) -> Result<(), store::TouchFullUserListError> {
    let now = self.clock.clock().now();
    let mut tx = self.database.begin().await.map_err(WeakError::wrap)?;

    touch_user_list(self.uuid_generator.uuid_generator(), &mut tx, now, &req.users).await?;
    for user in &req.users {
      touch_user_display_name(&mut tx, now, user.id, &user.name).await?;
      touch_user_custom_fields(
        &mut tx,
        now,
        user.id,
        user.desc.as_ref(),
        user.status.as_ref(),
        &user.old_names,
        user.city.as_deref(),
        user.country.as_deref(),
      )
      .await?;
    }

    tx.commit().await.map_err(WeakError::wrap)?;

    Ok(())
  }
}

#[async_trait]
impl<TyClock, TyDatabase, TyUuidGenerator> Handler<store::TouchSafeUserList>
  for SqliteTwinoidStore<TyClock, TyDatabase, TyUuidGenerator>
where
  TyClock: ClockRef,
  TyDatabase: SyncRef<Pool<Sqlite>>,
  TyUuidGenerator: UuidGeneratorRef,
{
  async fn handle(&self, req: store::TouchSafeUserList) -> Result<(), store::TouchSafeUserListError> {
    let now = self.clock.clock().now();
    let mut tx = self.database.begin().await.map_err(WeakError::wrap)?;
    touch_user_list(self.uuid_generator.uuid_generator(), &mut tx, now, &req.users).await?;
    tx.commit().await.map_err(WeakError::wrap)?;

    Ok(())
  }
}

fn to_latest_temporal<T>(period: Instant, latest: Instant, value: T) -> LatestTemporal<T> {
  LatestTemporal {
    latest: ForeignSnapshot {
      period: PeriodLower::new(period, None),
      retrieved: ForeignRetrieved { latest },
      value,
    },
  }
}

async fn touch_user_id(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  tid_uid: TwinoidUserId,
) -> Result<(), WeakError> {
  let res = sqlx::query(
    r"
    INSERT INTO twinoid_user(twinoid_user_id, retrieved_at)
    VALUES (?, ?)
    ON CONFLICT DO NOTHING;
    ",
  )
  .bind(tid_uid.get())
  .bind(now)
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert!(res.rows_affected() <= 1);

  Ok(())
}

async fn touch_twinoid_access_token(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  token: &TwinoidAccessToken,
) -> Result<(), WeakError> {
  // language=SQLite
  let _res = sqlx::query::<Sqlite>(
    r"
    UPDATE twinoid_access_token
    SET period = json_insert(period, '$.end', ?)
    WHERE twinoid_user_id = ?
      AND json_extract(period, '$.end') IS NULL;
  ",
  )
  .bind(now)
  .bind(token.twinoid_user_id.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap);

  // language=SQLite
  let res = sqlx::query::<Sqlite>(
    r#"
    INSERT INTO twinoid_access_token (period, retrieved_at, _twinoid_access_token_hash,
      twinoid_user_id, expired_at, twinoid_access_token)
    VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?, ?)
    ON CONFLICT DO NOTHING;
  "#,
  )
  .bind(now)
  .bind(now)
  .bind(token.key.as_str().as_bytes())
  .bind(token.twinoid_user_id.get())
  .bind(token.expires_at)
  .bind(token.key.as_str().as_bytes())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert_eq!(res.rows_affected(), 1);

  Ok(())
}

async fn touch_twinoid_refresh_token(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  token: &TwinoidRefreshToken,
) -> Result<(), WeakError> {
  // language=SQLite
  let _res = sqlx::query::<Sqlite>(
    r"
      UPDATE twinoid_refresh_token
      SET period = json_insert(period, '$.end', ?)
      WHERE twinoid_user_id = ?
        AND json_extract(period, '$.end') IS NULL;
    ",
  )
  .bind(now)
  .bind(token.twinoid_user_id.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap);

  // language=SQLite
  let res = sqlx::query::<Sqlite>(
    r#"
      INSERT INTO twinoid_refresh_token (period, retrieved_at, _twinoid_refresh_token_hash,
        twinoid_user_id, twinoid_refresh_token)
      VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?)
      ON CONFLICT DO NOTHING;
    "#,
  )
  .bind(now)
  .bind(now)
  .bind(token.key.as_str().as_bytes())
  .bind(token.twinoid_user_id.get())
  .bind(token.key.as_str().as_bytes())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert_eq!(res.rows_affected(), 1);

  Ok(())
}

async fn touch_user_display_name(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  user: TwinoidUserId,
  name: &TwinoidUserDisplayName,
) -> Result<(), WeakError> {
  // language=SQLite
  let _res = sqlx::query::<Sqlite>(
    r"
      UPDATE twinoid_user_display_name_history
      SET period = json_insert(period, '$.end', ?)
      WHERE twinoid_user_id = ?
        AND json_extract(period, '$.end') IS NULL;
    ",
  )
  .bind(now)
  .bind(user.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap);

  // language=SQLite
  let res = sqlx::query::<Sqlite>(
    r#"
      INSERT INTO twinoid_user_display_name_history(period, retrieved_at,
      twinoid_user_id, display_name)
      VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?)
      ON CONFLICT DO NOTHING;
    "#,
  )
  .bind(now)
  .bind(now)
  .bind(user.get())
  .bind(name.as_str())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert_eq!(res.rows_affected(), 1);

  Ok(())
}

async fn touch_site(tx: &mut Transaction<'_, Sqlite>, now: Instant, site: FullSite) -> Result<(), WeakError> {
  use Restrict::*;

  // language=SQLite
  let res = sqlx::query::<Sqlite>(
    r"
      INSERT INTO twinoid_site(twinoid_site_id, retrieved_at)
      VALUES (?, ?)
      ON CONFLICT DO NOTHING;
    ",
  )
  .bind(site.id.get())
  .bind(now)
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert!(res.rows_affected() <= 1);

  if let Allow(icon) = site.icon.as_ref() {
    touch_remote_image(tx, now, icon.url.as_url()).await?;
  }

  match (site.name, site.host, site.icon, site.lang, site.like, site.status) {
    (Allow(name), Allow(host), Allow(icon), Allow(lang), Allow(like), Allow(status)) => {
      let res = sqlx::query::<Sqlite>(
        r"
          UPDATE twinoid_site_history
          SET retrieved_at = json_insert(retrieved_at, '$[#]', ?)
          WHERE twinoid_site_id = ?;
        ",
      )
      .bind(now)
      .bind(site.id.get())
      .execute(&mut **tx)
      .await
      .map_err(WeakError::wrap)?;

      if res.rows_affected() == 0 {
        let res = sqlx::query::<Sqlite>(
          r"
            INSERT INTO twinoid_site_history (period, retrieved_at, twinoid_site_id,
              name, host, icon, locale, like_url, like_title, status)
            VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT DO NOTHING;
          ",
        )
        .bind(now)
        .bind(now)
        .bind(site.id.get())
        .bind(name)
        .bind(host.as_str())
        .bind(icon.url.as_url().to_string())
        .bind(lang.map(TwinoidLocale::into_locale_id))
        .bind(like.url.to_string())
        .bind(like.title)
        .bind(status)
        .execute(&mut **tx)
        .await
        .map_err(WeakError::wrap)?;

        assert!(res.rows_affected() <= 1);
      }
    }
    (Deny, Deny, Deny, Deny, Deny, Deny) => {
      // Nothing to do
    }
    _ => {
      return Err(WeakError::new(
        "unexpected combination of present and missing `Site` fields",
      ));
    }
  }

  if let Allow(infos) = site.infos {
    for info in infos {
      touch_site_info(tx, now, site.id, info).await?;
    }
  }

  Ok(())
}

async fn touch_site_info(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  site_id: TwinoidSiteId,
  site_info: FullSiteInfo,
) -> Result<(), WeakError> {
  touch_remote_image(tx, now, site_info.cover.url.as_url()).await?;

  let res = sqlx::query::<Sqlite>(
    r"
      UPDATE twinoid_site_info
      SET retrieved_at = json_insert(retrieved_at, '$[#]', ?)
      WHERE twinoid_site_info_id = ?;
    ",
  )
  .bind(now)
  .bind(site_info.id.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  if res.rows_affected() == 0 {
    let res = sqlx::query::<Sqlite>(
      r"
        INSERT INTO twinoid_site_info (period, retrieved_at, twinoid_site_info_id, twinoid_site_id,
          locale, cover, tag_line, description, tid)
        VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT DO NOTHING;
      ",
    )
    .bind(now)
    .bind(now)
    .bind(site_info.id.get())
    .bind(site_id.get())
    .bind(site_info.lang.into_locale_id())
    .bind(site_info.cover.url.as_url().to_string())
    .bind(site_info.tag_line)
    .bind(site_info.description)
    .bind(site_info.tid)
    .execute(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

    assert!(res.rows_affected() <= 1);
  }

  for (rank, icon) in site_info.icons.iter().enumerate() {
    let rank = u32::try_from(rank).map_err(WeakError::wrap)?;
    touch_site_icon(tx, now, site_id, icon, rank).await?;
  }

  Ok(())
}

async fn touch_site_icon(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  site_id: TwinoidSiteId,
  icon: &SiteIcon,
  rank: u32,
) -> Result<(), WeakError> {
  touch_remote_image(tx, now, icon.url.as_url()).await?;

  let res = sqlx::query::<Sqlite>(
    r"
      UPDATE twinoid_site_icon
      SET retrieved_at = json_insert(retrieved_at, '$[#]', ?)
      WHERE twinoid_site_id = ?;
    ",
  )
  .bind(now)
  .bind(site_id.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  if res.rows_affected() == 0 {
    let res = sqlx::query::<Sqlite>(
      r"
        INSERT INTO twinoid_site_icon (period, retrieved_at, twinoid_site_id, tag,
          alt_tag, url, type, _rank)
        VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?, ?, ?, ?)
        ON CONFLICT DO NOTHING;
      ",
    )
    .bind(now)
    .bind(now)
    .bind(site_id.get())
    .bind(&icon.tag)
    .bind(icon.alt_tag.as_ref())
    .bind(icon.url.as_url().as_str())
    .bind(&icon.typ)
    .bind(rank)
    .execute(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

    assert!(res.rows_affected() <= 1);
  }

  Ok(())
}

async fn touch_remote_image(tx: &mut Transaction<'_, Sqlite>, now: Instant, url: &Url) -> Result<(), WeakError> {
  // language=SQLite
  let res = sqlx::query::<Sqlite>(
    r"
      INSERT INTO remote_image(url, created_at)
      VALUES (?, ?)
      ON CONFLICT DO NOTHING;
    ",
  )
  .bind(url.as_str())
  .bind(now)
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert!(res.rows_affected() <= 1);

  Ok(())
}

#[allow(clippy::type_complexity)]
async fn touch_user_list<
  TyUuidGenerator: UuidGenerator + ?Sized,
  TyName,
  TyOldNames,
  TyCity,
  TyCountry,
  TyDesc,
  TyStatus,
>(
  uuid_generator: &TyUuidGenerator,
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  users: &[User<
    TwinoidUserId,
    TyName,
    Option<UrlRef>,
    TwinoidLocale,
    Option<HtmlFragment>,
    TyOldNames,
    Vec<FullSiteUser>,
    Like<Url, u32>,
    Option<TwinoidGender>,
    Option<Date>,
    TyCity,
    TyCountry,
    TyDesc,
    TyStatus,
    Restrict<Vec<Contact<bool, Box<User>>>>,
    Missing,
    Missing,
  >],
) -> Result<(), WeakError> {
  let mut missing_relations = MissingUserRelations::from_users(users);
  let existing = get_existing_sites(tx, &missing_relations.sites)
    .await
    .map_err(WeakError::wrap)?;

  for site in existing {
    missing_relations.sites.remove(&site);
  }

  for stat in &STATS {
    missing_relations.stats.remove(&(stat.site_id, stat.key.to_string()));
  }

  for achievement in &ACHIEVEMENTS {
    missing_relations
      .achievements
      .remove(&(achievement.site_id, achievement.key.to_string()));
  }

  if !missing_relations.stats.is_empty() || !missing_relations.achievements.is_empty() {
    for u in users.iter() {
      for site_user in u.sites.iter() {
        let site = TwinoidSiteIdRef { id: site_user.site.id };
        if let Some(stats) = site_user.stats.as_ref() {
          for stat in stats {
            let stat_key = (site_user.site.id, stat.id.clone());
            if missing_relations.stats.contains(&stat_key) {
              touch_stat(tx, now, site, &stat.clone().into_stat_metadata()).await?;
              missing_relations.stats.remove(&stat_key);
            }
          }
        }
        if let Some(achievements) = site_user.achievements.as_ref() {
          for achievement in achievements {
            let achievement_key = (site_user.site.id, achievement.id.clone());
            if missing_relations.achievements.contains(&achievement_key) {
              touch_achievement(tx, now, site, &achievement.clone().into_achievement_metadata()).await?;
              missing_relations.achievements.remove(&achievement_key);
            }
          }
        }
      }
    }
  }

  if !missing_relations.is_empty() {
    return Err(WeakError::wrap(store::TouchSafeUserListError::MissingRelations(
      missing_relations,
    )));
  }

  let mut contacts: BTreeSet<(TwinoidUserId, TwinoidUserId)> = BTreeSet::new();
  let mut touched_user_ids = HashSet::new();
  for user in users.iter() {
    touch_user(uuid_generator, tx, now, user).await?;
    touched_user_ids.insert(user.id);
    match user.contacts.as_ref() {
      Restrict::Deny => {
        continue;
      }
      Restrict::Allow(clist) => {
        for contact in clist.iter() {
          if !touched_user_ids.contains(&contact.user.id) {
            touch_user_id(tx, now, contact.user.id).await?;
            touched_user_ids.insert(user.id);
          }
          contacts.insert((user.id, contact.user.id));
          if contact.friend {
            contacts.insert((contact.user.id, user.id));
          }
        }
      }
    }
  }

  for (sender, receiver) in contacts {
    touch_contact(tx, now, sender, receiver, true).await?;
  }

  Ok(())
}

async fn get_existing_sites(
  tx: &mut Transaction<'_, Sqlite>,
  sites: &BTreeSet<TwinoidSiteId>,
) -> Result<Vec<TwinoidSiteId>, WeakError> {
  #[derive(Debug, sqlx::FromRow)]
  struct Row {
    twinoid_site_id: u32,
  }

  // language=Sqlite
  let rows: Vec<Row> = sqlx::query_as::<Sqlite, Row>(
    r#"
      SELECT twinoid_site_id
      FROM twinoid_site
    "#,
  )
  .fetch_all(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  let existing_sites: Vec<TwinoidSiteId> = sites
    .iter()
    .filter(|site| rows.iter().any(|row| row.twinoid_site_id == site.get()))
    .copied()
    .collect();

  Ok(existing_sites)
}

async fn touch_stat(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  site: TwinoidSiteIdRef,
  stat: &StatMetadata,
) -> Result<(), WeakError> {
  if let Some(icon) = stat.icon.as_ref() {
    touch_remote_image(tx, now, icon.url.as_url()).await?;
  }

  let res = sqlx::query::<Sqlite>(
    r"
    INSERT INTO twinoid_stat(twinoid_site_id, twinoid_stat_key, name, description, icon, rare, social)
    VALUES (?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT DO NOTHING;
    ",
  )
  .bind(site.id.get())
  .bind(stat.id.as_str())
  .bind(stat.name.as_str())
  .bind(stat.description.as_deref())
  .bind(stat.icon.as_ref().map(|i| i.url.as_url().to_string()))
  .bind(stat.rare)
  .bind(stat.social)
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert!(res.rows_affected() <= 1);

  Ok(())
}

async fn touch_achievement(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  site: TwinoidSiteIdRef,
  achievement: &AchievementMetadata,
) -> Result<(), WeakError> {
  if let Some(icon) = achievement.data.url.as_ref() {
    touch_remote_image(tx, now, icon.as_url()).await?;
  }

  let res = sqlx::query::<Sqlite>(
    r"
    INSERT INTO twinoid_achievement(twinoid_site_id, twinoid_achievement_key, name, stat, score, points, npoints, description, rank, data_type, data_title, data_url, data_prefix, data_suffix)
    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT DO NOTHING;
    ",
  )
  .bind(site.id.get())
  .bind(achievement.id.as_str())
  .bind(achievement.name.as_str())
  .bind(achievement.stat.as_str())
  .bind(achievement.score)
  .bind(achievement.points)
  .bind(achievement.npoints)
  .bind(achievement.description.as_str())
  .bind(achievement.index)
  .bind(achievement.data.typ.as_str())
  .bind(achievement.data.title.as_deref())
  .bind(achievement.data.url.as_ref().map(|u| u.as_url().to_string()))
  .bind(achievement.data.prefix)
  .bind(achievement.data.suffix)
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert!(res.rows_affected() <= 1);

  Ok(())
}

#[allow(clippy::type_complexity)]
async fn touch_user<
  TyUuidGenerator: UuidGenerator + ?Sized,
  TyName,
  TyOldNames,
  TyCity,
  TyCountry,
  TyDesc,
  TyStatus,
>(
  uuid_generator: &TyUuidGenerator,
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  user: &User<
    TwinoidUserId,
    TyName,
    Option<UrlRef>,
    TwinoidLocale,
    Option<HtmlFragment>,
    TyOldNames,
    Vec<FullSiteUser>,
    Like<Url, u32>,
    Option<TwinoidGender>,
    Option<Date>,
    TyCity,
    TyCountry,
    TyDesc,
    TyStatus,
    Restrict<Vec<Contact<bool, Box<User>>>>,
    Missing,
    Missing,
  >,
) -> Result<(), WeakError> {
  let tid_user = TwinoidUserIdRef::from(user.id);
  touch_user_id(tx, now, user.id).await?;
  touch_user_history(
    tx,
    now,
    user.id,
    user.locale.into_locale_id(),
    user.picture.as_ref().map(|p| p.url.as_url()),
    user.title.as_ref(),
    &user.like.url,
    user.like.likes,
    user.gender,
    user.birthday,
  )
  .await?;

  let mut missing_sites: BTreeSet<TwinoidSiteId> = {
    let mut sites = BTreeSet::new();
    sites.extend(SITES.iter().map(|s| s.id));
    sites.extend(RESTRICTED_SITES.into_iter());
    sites
  };

  for site_user in user.sites.iter() {
    let site_user_id = match site_user.real_id {
      Some(id) => id,
      None => {
        continue;
      }
    };
    let site = TwinoidSiteIdRef::from(site_user.site.id);
    let site_user_ref = TwinoidSiteUserIdRef { site, id: site_user_id };
    touch_site_user_id(tx, now, site_user_ref).await?;
    touch_site_user_link(tx, now, tid_user, site, Some(site_user_ref.id)).await?;
    touch_site_user_history(
      uuid_generator,
      tx,
      now,
      site_user_ref,
      site_user.link.as_deref(),
      site_user.stats.as_deref(),
      site_user.achievements.as_deref(),
      site_user.points,
      site_user.npoints,
    )
    .await?;
    missing_sites.remove(&site_user.site.id);
  }
  for missing_site in missing_sites {
    touch_site_user_link(tx, now, tid_user, missing_site.into(), None).await?;
  }

  Ok(())
}

#[allow(clippy::too_many_arguments)]
async fn touch_user_history(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  user: TwinoidUserId,
  locale: LocaleId,
  picture: Option<&Url>,
  title: Option<&HtmlFragment>,
  like_url: &Url,
  like_count: u32,
  gender: Option<TwinoidGender>,
  birthday: Option<Date>,
) -> Result<(), WeakError> {
  if let Some(picture) = picture {
    touch_remote_image(tx, now, picture).await?;
  }

  let res = sqlx::query::<Sqlite>(
    r"
      UPDATE twinoid_user_history
      SET retrieved_at = json_insert(retrieved_at, '$[#]', ?)
      WHERE twinoid_user_id = ?;
    ",
  )
  .bind(now)
  .bind(user.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  if res.rows_affected() == 0 {
    let res = sqlx::query::<Sqlite>(
      r"
        INSERT INTO twinoid_user_history(period, retrieved_at, twinoid_user_id, picture, locale, title, like_url, like_count, gender, birthday)
        VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT DO NOTHING;
      "
    )
    .bind(now)
    .bind(now)
    .bind(user.get())
    .bind(picture.map(|u| u.as_str()))
    .bind(locale)
    .bind(title)
    .bind(like_url.as_str())
    .bind(like_count)
    .bind(gender)
    .bind(birthday.map(|b| b.into_chrono()))
    .execute(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

    assert!(res.rows_affected() <= 1);
  }

  Ok(())
}

async fn touch_site_user_id(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  site_user: TwinoidSiteUserIdRef,
) -> Result<(), WeakError> {
  let res = sqlx::query::<Sqlite>(
    r#"
    INSERT INTO twinoid_site_user(twinoid_site_id, twinoid_site_user_id, retrieved_at)
    VALUES (?, ?, ?)
    ON CONFLICT DO NOTHING;
  "#,
  )
  .bind(site_user.site.id.get())
  .bind(site_user.id.get())
  .bind(now)
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert!(res.rows_affected() <= 1);

  Ok(())
}

async fn touch_site_user_link(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  tid_user: TwinoidUserIdRef,
  site: TwinoidSiteIdRef,
  site_user_id: Option<TwinoidSiteUserId>,
) -> Result<(), WeakError> {
  let res = sqlx::query::<Sqlite>(
    r"
      UPDATE twinoid_site_user_link
      SET retrieved_at = json_insert(retrieved_at, '$[#]', ?)
      WHERE twinoid_site_id = ?
        AND twinoid_user_id = ?;
    ",
  )
  .bind(now)
  .bind(site.id.get())
  .bind(tid_user.id.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  if res.rows_affected() == 0 {
    let res = sqlx::query::<Sqlite>(
      r"
      INSERT INTO twinoid_site_user_link(period, retrieved_at, twinoid_user_id, twinoid_site_id, twinoid_site_user_id)
      VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?)
      ON CONFLICT DO NOTHING;",
    )
    .bind(now)
    .bind(now)
    .bind(tid_user.id.get())
    .bind(site.id.get())
    .bind(site_user_id.map(|v| v.get()))
    .execute(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

    assert!(res.rows_affected() <= 1);
  }

  Ok(())
}

#[allow(clippy::too_many_arguments)]
async fn touch_site_user_history<TyUuid: UuidGenerator + ?Sized>(
  uuid_generator: &TyUuid,
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  site_user: TwinoidSiteUserIdRef,
  link: Option<&str>,
  stats: Option<&[FullStat]>,
  achievements: Option<&[FullAchievement]>,
  points: Option<i32>,
  npoints: Option<f64>,
) -> Result<(), WeakError> {
  let stats = if let Some(stats) = stats {
    let stat_map: BTreeMap<String, i32> = stats.iter().map(|s| (s.id.clone(), s.score)).collect();
    let map_id = touch_stat_map(tx, site_user.site, &stat_map, uuid_generator.next()).await?;
    Some(map_id)
  } else {
    None
  };

  println!("{:?}", achievements);

  let achievements: Option<Uuid> = if let Some(achievements) = achievements {
    let mut achievement_set: BTreeSet<String> = BTreeSet::new();
    for achievement in achievements {
      achievement_set.insert(achievement.id.clone());
      touch_user_achievement_unlock_time(tx, site_user, &achievement.id, achievement.date.into_instant()).await?;
    }
    let set_id = touch_achievement_set(tx, site_user.site, &achievement_set, uuid_generator.next()).await?;
    Some(set_id)
  } else {
    None
  };

  let _res = sqlx::query::<Sqlite>(
    r"
      UPDATE twinoid_site_user_history
      SET period = json_insert(period, '$.end', ?)
      WHERE twinoid_site_id = ?
        AND twinoid_site_user_id = ?
        AND json_extract(period, '$.end') IS NULL;
    ",
  )
  .bind(now)
  .bind(site_user.site.id.get())
  .bind(site_user.id.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap);

  // language=SQLite
  let res = sqlx::query::<Sqlite>(
    r#"
      INSERT INTO twinoid_site_user_history(period, retrieved_at,
      twinoid_site_id, twinoid_site_user_id, link, stats, achievements, points, npoints)
      VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT DO NOTHING;
    "#,
  )
  .bind(now)
  .bind(now)
  .bind(site_user.site.id.get())
  .bind(site_user.id.get())
  .bind(link)
  .bind(stats)
  .bind(achievements)
  .bind(points)
  .bind(npoints)
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert_eq!(res.rows_affected(), 1);

  Ok(())
}

async fn touch_stat_map(
  tx: &mut Transaction<'_, Sqlite>,
  site: TwinoidSiteIdRef,
  stats: &BTreeMap<String, i32>,
  new_id: Uuid,
) -> Result<Uuid, WeakError> {
  let map_id = {
    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      twinoid_user_stat_map_id: Uuid,
    }

    let row: Option<Row> = sqlx::query_as::<Sqlite, Row>(
      r"
        SELECT twinoid_user_stat_map_id FROM
        twinoid_user_stat_map
        WHERE twinoid_site_id = ?
        AND _sha3_256 = ?;
        ",
    )
    .bind(site.id.get())
    .bind(serde_json::to_string(&(stats)).unwrap())
    .fetch_optional(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

    row
  };

  let stat_map_id = match map_id {
    Some(t_id) => {
      let res = sqlx::query::<Sqlite>(
        r"
          UPDATE twinoid_user_stat_map
          SET _sha3_256 = ?
          WHERE twinoid_user_stat_map_id = ?
          ",
      )
      .bind(serde_json::to_string(&(stats)).unwrap())
      .bind(t_id.twinoid_user_stat_map_id)
      .execute(&mut **tx)
      .await
      .map_err(WeakError::wrap)?;

      assert_eq!(res.rows_affected(), 1);

      t_id.twinoid_user_stat_map_id
    }
    None => {
      let res = sqlx::query::<Sqlite>(
        r"
          INSERT INTO twinoid_user_stat_map(twinoid_user_stat_map_id, twinoid_site_id, _sha3_256)
          VALUES(?, ?, ?);
          ",
      )
      .bind(new_id)
      .bind(site.id.get())
      .bind(serde_json::to_string(&(stats)).unwrap())
      .execute(&mut **tx)
      .await
      .map_err(WeakError::wrap)?;

      assert_eq!(res.rows_affected(), 1);

      new_id
    }
  };

  if stat_map_id == new_id {
    // Newly created map: fill its content
    for (stat_key, score) in stats {
      let res = sqlx::query::<Sqlite>(
        r"
        INSERT INTO twinoid_user_stat_map_item(twinoid_user_stat_map_id, twinoid_site_id, twinoid_stat_key, score)
        VALUES (?, ?, ?, ?);
      ",
      )
      .bind(stat_map_id)
      .bind(site.id.get())
      .bind(stat_key)
      .bind(score)
      .execute(&mut **tx)
      .await
      .map_err(WeakError::wrap)?;

      assert_eq!(res.rows_affected(), 1);
    }
  } else {
    // Re-using old id, check for hash collision
    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      twinoid_stat_key: String,
      score: i32,
    }

    let rows: Vec<Row> = sqlx::query_as::<_, Row>(
      r"
      SELECT twinoid_stat_key, score
      FROM twinoid_user_stat_map_item
      WHERE twinoid_user_stat_map_id = ?;
    ",
    )
    .bind(stat_map_id)
    .fetch_all(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

    let actual: BTreeMap<String, i32> = rows.into_iter().map(|r| (r.twinoid_stat_key, r.score)).collect();

    assert_eq!(actual, *stats);
  }

  Ok(stat_map_id)
}

async fn touch_user_achievement_unlock_time(
  tx: &mut Transaction<'_, Sqlite>,
  site_user: TwinoidSiteUserIdRef,
  achievement_key: &str,
  time: Instant,
) -> Result<(), WeakError> {
  println!("{:?}", time);

  let res = sqlx::query::<Sqlite>(
    r#"
    INSERT INTO twinoid_user_achievement_unlock_time(twinoid_site_id, twinoid_site_user_id, twinoid_achievement_key, unlocked_at)
    VALUES (?, ?, ?, ?)
    ON CONFLICT DO NOTHING;
    "#,
    )
      .bind(site_user.site.id.get())
      .bind(site_user.id.get())
      .bind(achievement_key)
      .bind(time)
      .execute(&mut **tx)
      .await
      .map_err(WeakError::wrap)?;

  assert!(res.rows_affected() <= 1);

  Ok(())
}

async fn touch_achievement_set(
  tx: &mut Transaction<'_, Sqlite>,
  site: TwinoidSiteIdRef,
  achievements: &BTreeSet<String>,
  new_id: Uuid,
) -> Result<Uuid, WeakError> {
  let set_id = {
    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      twinoid_user_achievement_set_id: Uuid,
    }

    let row: Option<Row> = sqlx::query_as::<Sqlite, Row>(
      r"
        SELECT twinoid_user_achievement_set_id
        FROM twinoid_user_achievement_set
        WHERE twinoid_site_id = ?
        AND _sha3_256 = ?;
        ",
    )
    .bind(site.id.get())
    .bind(serde_json::to_string(&(achievements)).unwrap())
    .fetch_optional(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

    row
  };

  let achievement_map_id = match set_id {
    Some(t_id) => {
      let res = sqlx::query::<Sqlite>(
        r"
          UPDATE twinoid_user_achievement_set
          SET _sha3_256 = ?
          WHERE twinoid_user_achievement_set_id = ?
          ",
      )
      .bind(serde_json::to_string(&(achievements)).unwrap())
      .bind(t_id.twinoid_user_achievement_set_id)
      .execute(&mut **tx)
      .await
      .map_err(WeakError::wrap)?;

      assert_eq!(res.rows_affected(), 1);

      t_id.twinoid_user_achievement_set_id
    }
    None => {
      let res = sqlx::query::<Sqlite>(
        r"
          INSERT INTO twinoid_user_achievement_set(twinoid_user_achievement_set_id, twinoid_site_id, _sha3_256)
          VALUES(?, ?, ?);
          ",
      )
      .bind(new_id)
      .bind(site.id.get())
      .bind(serde_json::to_string(&(achievements)).unwrap())
      .execute(&mut **tx)
      .await
      .map_err(WeakError::wrap)?;

      assert_eq!(res.rows_affected(), 1);

      new_id
    }
  };

  if achievement_map_id == new_id {
    // Newly created map: fill its content
    for achievement_key in achievements {
      let res = sqlx::query::<Sqlite>(
        r"
        INSERT INTO twinoid_user_achievement_set_item(twinoid_user_achievement_set_id, twinoid_site_id, twinoid_achievement_key)
        VALUES (?, ?, ?);
      ",
      )
      .bind(achievement_map_id)
      .bind(site.id.get())
      .bind(achievement_key)
      .execute(&mut **tx)
      .await
      .map_err(WeakError::wrap)?;

      assert_eq!(res.rows_affected(), 1);
    }
  } else {
    // Re-using old id, check for hash collision
    #[derive(Debug, sqlx::FromRow)]
    struct Row {
      twinoid_achievement_key: String,
    }

    let rows: Vec<Row> = sqlx::query_as::<_, Row>(
      r"
      SELECT twinoid_achievement_key
      FROM twinoid_user_achievement_set_item
      WHERE twinoid_user_achievement_set_id = ?;
    ",
    )
    .bind(achievement_map_id)
    .fetch_all(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

    let actual: BTreeSet<String> = rows.into_iter().map(|r| r.twinoid_achievement_key).collect();

    assert_eq!(actual, *achievements);
  }

  Ok(achievement_map_id)
}

async fn touch_contact(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  user: TwinoidUserId,
  target: TwinoidUserId,
  is_contact: bool,
) -> Result<(), WeakError> {
  let _res = sqlx::query::<Sqlite>(
    r"
    UPDATE twinoid_contact
    SET period = json_insert(period, '$.end', ?)
    WHERE twinoid_user_id = ?
      AND json_extract(period, '$.end') IS NULL;
  ",
  )
  .bind(now)
  .bind(user.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap);

  // language=SQLite
  let res = sqlx::query::<Sqlite>(
    r#"
    INSERT INTO twinoid_contact(period, retrieved_at, twinoid_user_id, target, is_contact)
    VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?)
    ON CONFLICT DO NOTHING;
  "#,
  )
  .bind(now)
  .bind(now)
  .bind(user.get())
  .bind(target.get())
  .bind(is_contact)
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap)?;

  assert_eq!(res.rows_affected(), 1);

  Ok(())
}

#[allow(clippy::too_many_arguments)]
async fn touch_user_custom_fields(
  tx: &mut Transaction<'_, Sqlite>,
  now: Instant,
  user: TwinoidUserId,
  description: Option<&HtmlFragment>,
  status: Option<&HtmlFragment>,
  old_names: &[UserOldName],
  city: Option<&str>,
  country: Option<&str>,
) -> Result<(), WeakError> {
  let _res = sqlx::query::<Sqlite>(
    r"
      UPDATE twinoid_user_custom_fields
      SET period = json_insert(period, '$.end', ?)
      WHERE twinoid_user_id = ?
        AND json_extract(period, '$.end') IS NULL;
    ",
  )
  .bind(now)
  .bind(user.get())
  .execute(&mut **tx)
  .await
  .map_err(WeakError::wrap);

  // language=SQLite
  let res = sqlx::query::<Sqlite>(
    r#"
      INSERT INTO twinoid_user_custom_fields(period, retrieved_at, twinoid_user_id, description, status, old_names, city, country)
      VALUES (json_insert('{}', '$.start', ?), json_array(?), ?, ?, ?, ?, ?, ?)
      ON CONFLICT DO NOTHING;
    "#)
    .bind(now)
    .bind(now)
    .bind(user.get())
    .bind(description)
    .bind(status)
    .bind(serde_json::to_string(&old_names).unwrap())
    .bind(city)
    .bind(country)
    .execute(&mut **tx)
    .await
    .map_err(WeakError::wrap)?;

  assert_eq!(res.rows_affected(), 1);

  Ok(())
}

#[cfg(test)]
mod test {
  use std::sync::Arc;

  use eternaltwin_core::{clock::VirtualClock, core::Instant, twinoid::TwinoidStore, uuid::Uuid4Generator};
  use eternaltwin_db_schema::force_create_latest_sqlite;
  use serial_test::serial;
  use sqlx::sqlite::{SqliteConnectOptions, SqlitePoolOptions};

  use crate::test::TestApi;

  use super::SqliteTwinoidStore;

  async fn make_test_api() -> TestApi<Arc<VirtualClock>, Arc<dyn TwinoidStore>> {
    let config = eternaltwin_config::Config::for_test();
    let db_file = config.sqlite.file.value;
    std::fs::File::create(db_file.as_str()).expect("Failed to create Sqlite DB");

    let database = SqlitePoolOptions::new()
      .max_connections(1)
      .connect_with(SqliteConnectOptions::new().filename(db_file.as_str()))
      .await
      .expect("Creating in-memory sqlite suceeds");

    force_create_latest_sqlite(&database)
      .await
      .expect("db initialization suceeds");

    let database = Arc::new(database);

    let clock = Arc::new(VirtualClock::new(Instant::ymd_hms(2020, 1, 1, 0, 0, 0)));
    let uuid_generator = Arc::new(Uuid4Generator);

    let twinoid_store: Arc<dyn TwinoidStore> = Arc::new(
      SqliteTwinoidStore::new(Arc::clone(&clock), Arc::clone(&database), Arc::clone(&uuid_generator))
        .await
        .unwrap(),
    );

    TestApi { clock, twinoid_store }
  }

  #[tokio::test]
  #[serial]
  async fn test_empty() {
    crate::test::test_empty(make_test_api().await).await;
  }

  #[tokio::test]
  #[serial]
  async fn test_touch_user() {
    crate::test::test_touch_user(make_test_api().await).await;
  }

  #[tokio::test]
  #[serial]
  async fn test_get_missing_user() {
    crate::test::test_get_missing_user(make_test_api().await).await;
  }

  #[tokio::test]
  #[serial]
  async fn test_touch_drpg_fr() {
    crate::test::test_touch_drpg_fr(make_test_api().await).await;
  }

  #[tokio::test]
  #[serial]
  async fn test_touch_all_safe_users() {
    crate::test::test_touch_all_safe_users(make_test_api().await).await;
  }

  #[tokio::test]
  #[serial]
  async fn test_touch_all_full_users() {
    crate::test::test_touch_all_full_users(make_test_api().await).await;
  }
}
