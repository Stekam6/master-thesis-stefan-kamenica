-- See Eternaltwin documentation for SQLite for details abv

create table main.outbound_email (
  "outbound_email_id" blob not null, -- outbound_email_id
  "idempotency_key" blob not null, -- idempotency_key
  "created_by" blob not null, -- user_id
  "submitted_at" text not null, -- instant
  "deadline" text not null, -- instant
  "sender" text not null, -- email_address
  "recipient" text not null, -- email_address
  "payload_kind" text not null, -- email_payload_kind
  "payload_version" integer not null, -- u8
  "payload" text not null, -- jsonb
  "text_size" integer not null, -- u16
  "text_sha2_256" blob not null, -- digest_sha2_256
  "text_sha3_256" blob not null, -- digest_sha3_256
  "html_size" integer not null, -- u16
  "html_sha2_256" blob not null, -- digest_sha2_256
  "html_sha3_256" blob not null, -- digest_sha3_256
  "delivery_status" text not null, -- email_delivery_status
  "next_request_at" text null, -- instant
  "read_at" text null, -- instant
  primary key ("outbound_email_id")
) strict;

create table main.outbound_email_request (
  "outbound_email_request_id" blob not null check (length("outbound_email_request_id") = 16),
  "outbound_email_id" blob not null check (length("outbound_email_id") = 16),
  "period_start" text not null check (period_start = strftime('%FT%T+00:00', period_start)),
  "period_end" text not null check (period_end = strftime('%FT%T+00:00', period_end)),
  "status" text not null check ("status" in ('Pending', 'Cancelled', 'Timeout', 'Ok', 'Error')),
  "result_version" integer null,
  "result" blob null,
  primary key ("outbound_email_request_id"),
  constraint period_ck check (period_start < period_end),
  constraint result_ck check (result is null or (result is not null and result_version is not null)),
  constraint outbound_email_request__outbound_email__fk foreign key ("outbound_email_id") references outbound_email("outbound_email_id") on delete restrict on update restrict
) strict;

create table main.twinoid_user (
  "twinoid_user_id" integer not null,
  "retrieved_at" text not null,
  primary key ("twinoid_user_id")
) strict;

create table main.twinoid_site (
  "twinoid_site_id" integer not null,
  "retrieved_at" text not null,
  primary key ("twinoid_site_id")
) strict;

create table main.twinoid_user_display_name_history (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_user_id" integer not null,
  "display_name" text not null,
  primary key ("period", "twinoid_user_id"),
  constraint twinoid_user_display_name_history__twinoid_user__fk foreign key ("twinoid_user_id") references twinoid_user("twinoid_user_id") on delete restrict on update cascade
) strict;

create table main.twinoid_access_token (
  "period" text not null,
  "retrieved_at" text not null,
  "_twinoid_access_token_hash" blob not null,
  "twinoid_user_id" integer not null,
  "expired_at" text not null,
  "twinoid_access_token" blob not null,
  primary key ("period", "_twinoid_access_token_hash"),
  constraint twinoid_access_token__twinoid_user__fk foreign key ("twinoid_user_id") references twinoid_user("twinoid_user_id") on delete restrict on update cascade
) strict;

create table main.twinoid_refresh_token (
  "period" text not null,
  "retrieved_at" text not null,
  "_twinoid_refresh_token_hash" blob not null,
  "twinoid_user_id" integer not null,
  "twinoid_refresh_token" blob not null,
  primary key ("period", "_twinoid_refresh_token_hash"),
  constraint twinoid_refresh_token__twinoid_user__fk foreign key ("twinoid_user_id") references twinoid_user("twinoid_user_id") on delete restrict on update cascade
) strict;

create table main.twinoid_site_user_link (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_user_id" integer not null,
  "twinoid_site_id" integer not null,
  "twinoid_site_user_id" integer,
  primary key ("period", "twinoid_user_id", "twinoid_site_id"),
  constraint twinoid_site_user_link__twinoid_site_user__fk foreign key ("twinoid_site_id", "twinoid_site_user_id") references twinoid_site_user("twinoid_site_id", "twinoid_site_user_id") on delete restrict on update cascade,
  constraint twinoid_site_user_link__twinoid_user__fk foreign key ("twinoid_user_id") references twinoid_user("twinoid_user_id") on delete restrict on update cascade
) strict;

create table main.twinoid_site_history (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_site_id" integer not null,
  "name" text not null,
  "host" text not null,
  "icon" text not null,
  "locale" text,
  "like_url" text not null,
  "like_title" text,
  "status" text not null check ("status" in ('hide', 'open')),
  primary key ("period", "twinoid_site_id"),
  constraint twinoid_site_history__remote_image__fk foreign key ("icon") references remote_image("url") on delete restrict on update cascade,
  constraint twinoid_site_history__twinoid_site__fk foreign key ("twinoid_site_id") references twinoid_site("twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_site_user (
  "twinoid_site_id" integer not null,
  "twinoid_site_user_id" integer not null,
  "retrieved_at" text not null,
  primary key ("twinoid_site_id", "twinoid_site_user_id"),
  constraint twinoid_site_user__twinoid_site__fk foreign key ("twinoid_site_id") references twinoid_site("twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_user_stat_map (
  "twinoid_user_stat_map_id" blob not null,
  "twinoid_site_id" integer not null,
  "_sha3_256" text not null,
  primary key ("twinoid_user_stat_map_id"),
  unique ("twinoid_user_stat_map_id", "twinoid_site_id"),
  constraint twinoid_user_stat_map__twinoid_site__fk foreign key ("twinoid_site_id") references twinoid_site("twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_user_stat_map_item (
  "twinoid_user_stat_map_id" blob not null,
  "twinoid_site_id" integer not null,
  "twinoid_stat_key" text not null,
  "score" integer not null,
  primary key ("twinoid_user_stat_map_id", "twinoid_stat_key"),
  constraint twinoid_user_stat_map_item__twinoid_stat__fk foreign key ("twinoid_site_id", "twinoid_stat_key") references twinoid_stat("twinoid_site_id", "twinoid_stat_key") on delete restrict on update cascade,
  constraint twinoid_user_stat_map_item__twinoid_user_stat_map__fk foreign key ("twinoid_user_stat_map_id", "twinoid_site_id") references twinoid_user_stat_map("twinoid_user_stat_map_id", "twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_user_achievement_unlock_time (
  "twinoid_site_id" integer not null,
  "twinoid_site_user_id" integer not null,
  "twinoid_achievement_key" text not null,
  "unlocked_at" text,
  primary key ("twinoid_site_id", "twinoid_achievement_key"),
  constraint twinoid_user_achievement_unlock_time__twinoid_achievement__fk foreign key ("twinoid_site_id", "twinoid_achievement_key") references twinoid_achievement("twinoid_site_id", "twinoid_achievement_key") on delete restrict on update cascade,
  constraint twinoid_user_achievement_unlock_time__twinoid_site_user__fk foreign key ("twinoid_site_id", "twinoid_site_user_id") references twinoid_site_user("twinoid_site_id", "twinoid_site_user_id") on delete restrict on update cascade
) strict;

create table main.twinoid_user_achievement_set (
  "twinoid_user_achievement_set_id" blob not null,
  "twinoid_site_id" integer not null,
  "_sha3_256" text not null,
  primary key ("twinoid_user_achievement_set_id"),
  unique ("twinoid_user_achievement_set_id", "twinoid_site_id"),
  constraint twinoid_user_achievement_set__twinoid_site__fk foreign key ("twinoid_site_id") references twinoid_site("twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_user_achievement_set_item (
  "twinoid_user_achievement_set_id" blob not null,
  "twinoid_site_id" integer not null,
  "twinoid_achievement_key" text not null,
  primary key ("twinoid_user_achievement_set_id", "twinoid_achievement_key"),
  constraint twinoid_user_achievement_set_item__twinoid_achievement__fk foreign key ("twinoid_site_id", "twinoid_achievement_key") references twinoid_achievement("twinoid_site_id", "twinoid_achievement_key") on delete restrict on update cascade,
  constraint twinoid_user_achievement_set_item__twinoid_user_achievement_set__fk foreign key ("twinoid_user_achievement_set_id", "twinoid_site_id") references twinoid_user_achievement_set("twinoid_user_achievement_set_id", "twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_stat (
  "twinoid_site_id" integer not null,
  "twinoid_stat_key" text not null,
  "name" text not null,
  "description" text,
  "icon" text,
  "rare" integer not null,
  "social" integer not null,
  primary key ("twinoid_site_id", "twinoid_stat_key"),
  constraint twinoid_stat__remote_image__fk foreign key ("icon") references remote_image("url") on delete restrict on update cascade,
  constraint twinoid_stat__twinoid_site__fk foreign key ("twinoid_site_id") references twinoid_site("twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.remote_image (
  "url" text not null,
  "created_at" text not null,
  primary key ("url")
) strict;

create table main.twinoid_achievement (
  "twinoid_site_id" integer not null,
  "twinoid_achievement_key" text not null,
  "name" text not null,
  "stat" text not null,
  "score" integer not null,
  "points" integer not null,
  "npoints" real not null,
  "description" text not null,
  "rank" integer not null,
  "data_type" text not null,
  "data_title" text,
  "data_url" text,
  "data_prefix" integer,
  "data_suffix" integer,
  primary key ("twinoid_site_id", "twinoid_achievement_key"),
  constraint twinoid_achievement__remote_image__fk foreign key ("data_url") references remote_image("url") on delete restrict on update cascade,
  constraint twinoid_achievement__twinoid_site__fk foreign key ("twinoid_site_id") references twinoid_site("twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_site_info (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_site_info_id" integer not null,
  "twinoid_site_id" integer not null,
  "locale" text not null,
  "cover" text not null,
  "tag_line" text,
  "description" text not null,
  "tid" text not null,
  primary key ("twinoid_site_info_id")
  constraint twinoid_site_info__remote_image__fk foreign key ("cover") references remote_image("url") on delete restrict on update cascade,
  constraint twinoid_site_info__twinoid_site__fk foreign key ("twinoid_site_id") references twinoid_site("twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_site_icon (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_site_id" integer not null,
  "tag" text not null,
  "alt_tag" text,
  "url" text not null,
  "type" text not null,
  "_rank" integer not null,
  primary key ("period", "twinoid_site_id", "tag"),
  constraint twinoid_site_icon__remote_image__fk foreign key ("url") references remote_image("url") on delete restrict on update cascade,
  constraint twinoid_site_icon__twinoid_site__fk foreign key ("twinoid_site_id") references twinoid_site("twinoid_site_id") on delete restrict on update cascade
) strict;

create table main.twinoid_user_history (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_user_id" integer not null,
  "picture" text,
  "locale" text not null check ("locale" in ("fr-FR", "en-US", "es-SP", "de-DE")),
  "title" text,
  "like_url" text not null,
  "like_count" integer not null,
  "gender" text check ("gender" in ('male', 'female')),
  "birthday" text,
  primary key ("period", "twinoid_user_id")
  constraint twinoid_user_history__remote_image__fk foreign key ("picture") references remote_image("url") on delete restrict on update cascade,
  constraint twinoid_user_history__twinoid_user__fk foreign key ("twinoid_user_id") references twinoid_user("twinoid_user_id") on delete restrict on update cascade
) strict;

create table main.twinoid_site_user_history (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_site_id" integer not null,
  "twinoid_site_user_id" integer not null,
  "link" text,
  "stats" blob,
  "achievements" blob,
  "points" integer,
  "npoints" real,
  primary key ("period", "twinoid_site_id", "twinoid_site_user_id"),
  constraint twinoid_site_user_history__twinoid_user_achievement_set__fk foreign key ("achievements", "twinoid_site_id") references twinoid_user_achievement_set("twinoid_user_achievement_set_id", "twinoid_site_id") on delete restrict on update cascade,
  constraint twinoid_site_user_history__twinoid_user_stat_map__fk foreign key ("stats", "twinoid_site_id") references twinoid_user_stat_map("twinoid_user_stat_map_id", "twinoid_site_id") on delete restrict on update cascade,
  constraint twinoid_site_user_history__twinoid_site_user foreign key ("twinoid_site_id", "twinoid_site_user_id") references twinoid_site_user("twinoid_site_id", "twinoid_site_user_id") on delete restrict on update cascade
) strict;

create table main.twinoid_contact (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_user_id" integer not null,
  "target" integer not null,
  "is_contact" integer not null,
  primary key ("period", "twinoid_user_id", "target"),
  constraint twinoid_contact__twinoid_user__fk foreign key ("target") references twinoid_user("twinoid_user_id") on delete restrict on update cascade,
  constraint twinoid_contact__twinoid_user__fk foreign key ("twinoid_user_id") references twinoid_user("twinoid_user_id") on delete restrict on update cascade
) strict;

create table main.twinoid_user_custom_fields (
  "period" text not null,
  "retrieved_at" text not null,
  "twinoid_user_id" integer not null,
  "description" text,
  "status" text,
  "old_names" text,
  "city" text,
  "country" text,
  primary key ("period", "twinoid_user_id"),
  constraint twinoid_user_custom_fields__twinoid_user__fk foreign key ("twinoid_user_id") references twinoid_user("twinoid_user_id") on delete restrict on update cascade
) strict;
