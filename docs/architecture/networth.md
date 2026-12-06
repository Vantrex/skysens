# Networth (T074)

Networth tracking and the Networth tab in `/skysens bi`: networth now, its change over time by category, the most
valuable items, a co-op total. Data comes only from what the mod sees (read-only, containers the player opened); the
Hypixel profile API is **not** used. This page is the contract all networth tickets build on (T075 = this contract).
The constants and DTOs are in `shared/.../bi/event` and `shared/.../bi/api`; nothing behaves differently until the
later tickets use them.

## Overview

- The mod reads open container screens, the player's inventory and armor, the sidebar and the tab list into a local
  **snapshot store** per account and profile (with a "last seen" time per container). Nothing is read or stored while
  BI is off.
- A Java port of SkyHelper-Networth (MIT) in `shared/networth` values the store. **Re-pricing happens in the mod**:
  every reading values all stored snapshots at the prices of that moment, 4 runs: {buy order, insta buy} x {all,
  non-cosmetic}. The backend never re-prices.
- Prices: SkyHelper's market prices and Hypixel's item list are downloaded by our backend and fetched by the mod
  (local cache); the existing lowest BIN is the fallback.
- Recording goes through the BI pipeline (queue, per account, idempotent, opt-in): category totals as SNAPSHOT events,
  item changes as `networth.item` events.
- The backend feature `networth` keeps a projection of the current item set and serves three read endpoints; the
  feature `prices` serves the price feeds.

## Event types

All are persisted names (`EventTypes`, `AttributeKeys`, `NetworthCategories`). `coins` on these events is a value
**held**, not a gain: they are kept out of "Other events", any sum over all types, and `BiSessionCache`.

| `type` | kind | `key` | `amount` | `coins` | attributes |
|---|---|---|---|---|---|
| `networth.value` | SNAPSHOT | category | buy order value, everything | insta buy value | `items`, `unpriced`, `lastSeen`, `reading` |
| `networth.value.noncosmetic` | SNAPSHOT | category | buy order, non-cosmetic run | insta buy | as above |
| `networth.soulbound` | SNAPSHOT | category | soulbound part of `networth.value` (BO) | (IB) | as above |
| `networth.soulbound.noncosmetic` | SNAPSHOT | category | soulbound part of the non-cosmetic run (BO) | (IB) | as above |
| `networth.container` | SNAPSHOT | container key (`ENDER_CHEST_3`) | item count | buy order value | `readAt`, `source` (`MENU`, `INVENTORY`, `TAB_LIST`, `CHAT_DELTA`) |
| `networth.item` | MARK | Hypixel id (pets `TYPE;rarity index`) | count (0 for `REMOVE`) | buy order value | see below |
| `networth.reading` | MARK | - | buy order total | insta buy total | `seq`, `base`, `full`, `items`, `changes`, `unpriced` |

**Categories (18):** `PURSE`, `BANK_COOP`, `BANK_PERSONAL`, `INVENTORY`, `ARMOR`, `EQUIPMENT`, `WARDROBE`,
`ENDER_CHEST`, `BACKPACKS`, `PETS`, `ACCESSORIES`, `SACKS`, `MUSEUM`, `ESSENCE`, `PERSONAL_VAULT`, `QUIVER`,
`FISHING_BAG`, `POTION_BAG`. Purse and banks only get `networth.value`. "Leave soulbound out" = value minus soulbound
of the same run, so all 8 combinations are covered by the 4 types x 2 prices. A category is recorded when it changed
by at least 0.5 % or 100k coins since its last record, or after 6 hours (`EventLimits.NETWORTH_*`).

**`networth.item` attributes** (14 of 16, values at most 256 chars): `op` (`ADD`, `UPDATE`, `REMOVE`), `uid`
(identity), `container`, `name`, `ib` (insta buy value), `nc` / `ncib` (non-cosmetic values), `sb` (`true` if the
whole item is soulbound), `sbv` / `sbib` (soulbound portion of a tradeable item, absent when 0), `cos` (`true`),
`unpriced` (`true`), `lvl` (pets), `reading` (seq).

**Identity:** with a SkyBlock uuid, `u:` + the first 16 hex chars of SHA-256(`playerUuid|itemUuid`); raw item uuids
never leave the client. Without one: `s:<containerKey>|<itemId>|<variant>` (variant = first 8 hex chars of a hash of
the value-relevant NBT).

**Item list: full once, then changes.** The mod diffs against the last *sent* set. Every reading that sends anything
ends with a `networth.reading` marker (`seq` +1 per account and profile, `base` = previous sent seq, absent for a
full list; `full` = `true` for a full list). A full list sends every item as `ADD`; when its marker arrives, the
backend deletes the profile's rows with an older `last_seq`. A full list is sent the first time, after any local gap
(queue segments dropped, "Delete my data", changed backend or account) and every 7 days. A reading whose `base` is not
the last applied `seq` marks the profile `OUT_OF_SYNC`; the next full list clears it.

## Retention (the one exception)

`networth.item` and `networth.reading` events are deleted after **90 days** (`EventLimits.NETWORTH_ITEM_RETENTION_DAYS`),
by a daily backend job. Every other event, including all networth category totals and `networth.container`, is kept
indefinitely like other BI data. The projection tables (`networth_item`, `networth_sync`) are the current state and
are never pruned by age. `DELETE /me/data` removes them as well.

## REST API

All under `/api/v1` (`ApiPaths`), authenticated, `member` resolved like the stats endpoints (same 403 rules and
co-op grants: members who share see each other's totals and item lists).

| Method | Path | Params | Response |
|---|---|---|---|
| GET | `/networth/latest` | `profile` (required), `member`, `to` | `NetworthLatestResponse`: per category the 8 numbers (`NetworthValues`), containers with `lastSeen`, `syncState`, totals; with `member=ALL` per-member totals, every member's containers (with `owner`), `OUT_OF_SYNC` if any member's item list is (earliest `since`); `memberCount` is `null` (the backend doesn't know the co-op's size) |
| GET | `/networth/series` | `profile`, `member`, `from`, `to`, `bucket`, `tz` | `NetworthSeriesResponse`: per bucket and category the 8 numbers at the end of the bucket (carried forward). Only buckets with a reading get a point (plus the bucket of `from`, carrying the state from before it); the value stays the same until the next point. Series categories have `readAt` only (`items`, `unpriced`, `lastSeen` are `null`) |
| GET | `/networth/items` | `profile` (required), `member`, `mode` (`BO`/`IB`), `nonCosmetic`, `noSoulbound`, `container`, `limit` (at most 500), `offset` | `NetworthItemsResponse`: the priced items of the current set sorted by the selected value (`total` counts them), plus the unpriced items as a separate list (at most 100, by name) |
| GET | `/prices/market` | - | Flat JSON `id -> price` (SkyHelper's `pricesV2.json`), gzip, `ETag` / `If-None-Match` (304), `X-SkySens-Fetched-At` |
| GET | `/prices/catalog` | - | `NetworthCatalogResponse`: per item category, NPC sell price, soulbound, gemstone slots, upgrade costs, prestige; same caching |

**Co-op total:** the sum over the resolved owners, except `BANK_COOP`, which is one balance per profile (the newest
reading of any resolved owner). The per-member totals of `member=ALL` are each member's own networth (as with
`member=<uuid>`), their co-op bank reading included, so they add up to more than the co-op total.

**Values from the category events:** coin categories (`PURSE`, `BANK_*`) only have `networth.value`: non-cosmetic =
value, soulbound = 0. A missing `networth.value.noncosmetic` means no cosmetics (non-cosmetic = value, its soulbound
part = the soulbound part of the value); a missing soulbound reading is 0; a missing `coins` (insta buy) is the buy
order value.

**Item sort value** (`/networth/items`): the `mode`'s value of the run (`nonCosmetic`: the non-cosmetic one). With
`noSoulbound` soulbound items are left out and the soulbound portion of the others is subtracted; in the non-cosmetic
run that portion is scaled by non-cosmetic / value (the per-item approximation above).

The price feeds are authenticated and not under `/public`: SkyHelper's list has no license file, so it is served only
to our own logged-in players.

## Backend (T079)

Feature `networth` (hexagon, [backend.md](backend.md)); Flyway `V7__networth.sql`.

- **Tables.** `networth_item`: the current item set, PK (`player_uuid`, `profile_id`, `identity`), every value of
  the `networth.item` event in typed columns, `last_seq` (the reading that last wrote the row). `networth_sync`: per
  player and profile `seq` (last applied reading), `out_of_sync_since`, `error_seq`, `last_full_at`,
  `last_reading_at`. Category totals and containers are **not** copied: they are read from `event`.
- **Projection on ingest.** `IngestService` stores every event as always; the `networth.*` events it actually inserted
  (never a duplicate, so a re-sent batch is not applied twice) go to `ApplyNetworthEventsUseCase` in batch order, in the
  ingest's transaction. Events without a profile are ignored. `ADD`/`UPDATE` upsert the row (`last_seq` = `reading`),
  `REMOVE` deletes it. A `networth.reading` marker with `full` deletes the profile's rows whose `last_seq` is not its
  `seq` (so a reset seq on the client can't leave stale rows behind), and makes the set complete; any other marker
  whose `base` is not the stored `seq` marks it `OUT_OF_SYNC` (since the marker's time).
- **A projection error never fails the ingest.** Attributes are parsed and checked in Java first (`ItemChange`,
  `ReadingMarker`); the SQL of each event runs under a JDBC savepoint (`Savepoints`; Spring's `NESTED` propagation is
  not available with the JPA transaction manager on Hibernate). A malformed or failing event stays stored, the
  profile's set is marked `OUT_OF_SYNC` (`error_seq` = its reading; a full list with that very seq doesn't clear it,
  the next one does) and the error is logged at most once per player and hour.
- **Reads.** The read endpoints resolve `member` through query's `ResolveScopeUseCase` (the only access decision).
  Category totals and containers come from query's `SnapshotReadingsQuery` (newest SNAPSHOT per member, type and key,
  or per 15-minute slice for the series; built on `ScopeSql`, so the owner filter stays in one place). The combination
  rules live in `NetworthLedger` (domain, unit tested).
- **Retention.** `NetworthRetentionJob` (10 minutes after start, then every 24 hours) deletes `networth.item` and
  `networth.reading` events older than 90 days through the event feature's `PruneEventsUseCase` (chunks of 10,000
  that commit on their own; a partial index on `event (occurred_at)` for these two types keeps it cheap).
- **Deletion.** `DELETE /me/data` (all or one profile) also deletes the player's `networth_item` and `networth_sync`
  rows (`DeleteNetworthDataUseCase`, same transaction).
- **Migrations:** `V6` is the `prices` feature (N6), `V7` this one. Deploy V6 before or together with V7: Flyway
  rejects a lower version that shows up after a higher one was applied.

## Prices (mod)

In order: bazaar items by the price mode (as T072: buy order = highest buy order, insta buy = lowest sell offer);
everything else SkyHelper's price from the backend feed (or the cached copy); then our existing lowest BIN; then the
NPC sell price from the catalog; else 0 and `unpriced`. The mode only matters for bazaar items.

## Hypixel rules

Read-only: only menus the player opened, their own inventory, the sidebar, the tab list and chat; the mod never opens
a menu, clicks, pages or sends a command to refresh a container. No player data from the Hypixel API; the only
Hypixel HTTP data are the public keyless bazaar and items resources. Own data only, co-op data only through the
existing grants.

## Tickets

N0 contract (T075, this page), N1 engine in `shared/networth`, N2 readers and store, N2a menu dump command, N3 mod
recorder, N4 backend `networth` feature (Flyway V7), N5 Networth tab, N6 backend `prices` feature (Flyway V6). The
full design is `T074-design.md` in the (private) ticket repository.
