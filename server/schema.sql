-- Snap Spend sync schema for Neon Postgres (DECISIONS D80, D81).
-- Run once in the Neon console: project "snapspend" -> SQL Editor -> paste -> Run.
-- Safe to run again: everything is "if not exists".

-- Every write takes the next number; phones pull "everything after number N".
create sequence if not exists sync_seq;

-- One row per synced document: a receipt (with its items and adjustments), a main balance entry
-- (D105), or the whole
-- category list / store-name alias list (id 'all'). Last write wins by updated_at.
create table if not exists sync_docs (
  kind        text   not null check (kind in ('receipt', 'categories', 'aliases', 'balance', 'card')),
  id          text   not null,
  updated_at  bigint not null,             -- epoch ms, from the phone
  deleted_at  bigint,                      -- receipts only; copied from the body for easy queries
  body        jsonb  not null,             -- the document as the app sends it
  seq         bigint not null default nextval('sync_seq'),
  received_at timestamptz not null default now(),
  primary key (kind, id)
);
create index if not exists sync_docs_seq_idx on sync_docs (seq);

-- D105 (2026-12-01): main balance entries sync as kind 'balance'. A database created before then
-- needs this once (Neon console -> SQL Editor), before a phone with the balance feature syncs:
--   alter table sync_docs drop constraint if exists sync_docs_kind_check;
--   alter table sync_docs add constraint sync_docs_kind_check
--     check (kind in ('receipt', 'categories', 'aliases', 'balance'));
-- D134 (2026-12-22): cards sync as kind 'card'. Run this once before a phone with 2.4.0 syncs:
--   alter table sync_docs drop constraint if exists sync_docs_kind_check;
--   alter table sync_docs add constraint sync_docs_kind_check
--     check (kind in ('receipt', 'categories', 'aliases', 'balance', 'card'));

-- Phones allowed to sync. Only a SHA-256 hash of each token is stored.
-- Add one with the line printed by `npm run new-token` (in the server/ folder).
-- Revoke a phone: update sync_tokens set revoked_at = now() where device = '...';
create table if not exists sync_tokens (
  token_hash text primary key,             -- hex SHA-256 of the token
  device     text not null,
  created_at timestamptz not null default now(),
  revoked_at timestamptz,
  last_used  timestamptz
);

-- Handy view for looking at receipts in the console. Dropped first, because Postgres can't change a
-- column's type in place (total_ft was a 32-bit int before D164).
drop view if exists receipts_view;
create view receipts_view as
select
  id,
  body->>'store'                     as store,
  (body->>'date')::date              as date,
  (body->>'printedTotal')::bigint    as total_ft,
  body->>'kind'                      as kind,
  jsonb_array_length(body->'items')  as items,
  to_timestamp(updated_at / 1000.0)  as updated,
  deleted_at is not null             as deleted
from sync_docs
where kind = 'receipt';
