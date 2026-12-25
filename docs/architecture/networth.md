# Networth (T074)

Networth tracking and the Networth tab in `/skysens bi`: networth now, its change over time by category, the most
valuable items, a co-op total. Data comes only from what the mod sees (read-only, containers the player opened); the
Hypixel profile API is **not** used for tracking. The one exception is the on-demand **Networth (API)** view (T085,
[below](#networth-api-view-t085)): computed now, compared with the tracker, never stored. This page is the contract all networth tickets build on (T075 = this contract). The tab needs one profile; without one it offers a button per profile ([bi.md](bi.md#dashboard-t012)).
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

## Container readers and snapshot store (T080)

Package `skyblock/networth/` (mod). Read-only: the readers never click, page or open anything.

| Class | Role |
|---|---|
| `ContainerReader` (`AfterTickFeature`, registered in `FeatureService`) | Every tick: the open menu, if `NetworthMenus` knows its title. Stored once its content stayed the same for 2 ticks (players flip pages in well under a second; the game sends a page in one go) and the menu's frame has loaded (storage: top row; wardrobes: selector row; pets/accessory bag: at least one pet or accessory), and again after each change. A pets or accessory bag page `(n/m)` drops the stored pages above m. Banker and essence menus give coin and essence amounts. Every 30 s: player inventory, armor, the purse (sidebar), bank and essence (tab list), not within 5 s of joining or a server switch. Nothing in the Rift (own inventory, armor and equipment). Applies sack chat deltas |
| `NetworthMenus` (pure, tested) | Title -> `ContainerKind` + container key; which slots hold items. Only items with a SkyBlock id count (pets: `petInfo`); glass panes, buttons and the SkyBlock menu star don't |
| `ContainerKind` (persisted names) | Kind, its `NetworthCategories` category and whether it is read yet (`isActive`) |
| `ItemSnapshot`, `ContainerSnapshot`, `ScalarReading` | What is kept: Hypixel id, name, count, custom data as SNBT, SkyBlock uuid, soulbound / co-op soulbound lore flags, last lore line; per container `readAt` ("last seen") and `source` |
| `NetworthSnapshotStore` | Per account + profile, `config/skysens/networth/<playerUuid>/<profileId>.json.gz` (`SnapshotFile`, gzipped JSON, written atomically on the "SkySens Networth Store" thread, debounced 30 s, immediately on a profile switch, BI off and quit; a damaged file becomes `.broken-<millis>`). `view()` gives the containers with uuid items counted once (`SnapshotDedupe`: newest reading wins). Fires `NetworthSnapshotChangedEvent` when a container's content changed |

**Only while BI tracks.** `BiSessionTracker` turns the store on with `session.start` and off with `session.end`
(BI off, quit, profile switch, shutdown); off saves and unloads it and nothing is read. Readings wait until the
profile id is known (the design's in-memory hold before that was not needed). "Delete my data" deletes the account's
directory (`BiUploader`, after the queue purge). The store is never uploaded.

| Container | Title (confirmed by dumps where the tests have a fixture, `mod/src/test/resources/networth/menus/`) | Key | Read |
|---|---|---|---|
| Inventory, armor | player inventory 0-35, armor slots | `INVENTORY`, `ARMOR` | yes, every 30 s; skips the SkyBlock menu and the quiver's arrow item (`quiver_arrow`) |
| Purse | sidebar (`PurseParser`) | scalar `PURSE` | yes, every 30 s |
| Equipment | `Your Equipment and Stats` / `Stats & Equipment`, slots 10, 19, 28, 37 | `EQUIPMENT` | yes |
| Ender chest | `Ender Chest (n/m)`, content from slot 9 | `ENDER_CHEST_<n>` | yes |
| Backpacks | `<Type> Backpack (Slot #n)` (optional `✦`), content from slot 9 | `BACKPACK_<n>` | yes; the `Storage` overview is not read |
| Wardrobe | `(n/m) Armor Sets`, armor in slots 0-35, selector row 36-44 | `WARDROBE_<n>` | yes; the worn set is deduped by uuid |
| Equipment wardrobe | `(n/m) Equipment Sets`, same layout as the armor wardrobe (necklace, cloak, belt, gloves) | `EQUIPMENT_WARDROBE_<n>` | yes, category `EQUIPMENT`; the worn set is deduped by uuid against `EQUIPMENT` |
| Pets | `Pets`, `(n/m) Pets`, `Pets (n/m)`; slots 10-43 without the side columns | `PETS_<n>` | yes; a search view (`Pets: "..."`) is never stored; a page without pets counts as still loading (never stored); pages above m are dropped; uuid = `petInfo.uuid`, else `petInfo.uniqueId` (old pets), so pets are deduped across pages |
| Accessory bag | `Accessory Bag`, `(n/m) Accessory Bag`, `Accessory Bag (n/m)`; missing accessories show as gray dye (no id) | `ACCESSORY_BAG_<n>` | yes; a page without accessories counts as still loading (never stored); pages above m are dropped |
| Sacks | `<name> Sack`, lore `Stored: n/...`; Gemstones Sack: `Rough:`/`Flawed:`/`Fine:` lines, one entry per quality | `SACK_<NAME>` | yes, plus chat deltas (below) |
| Museum | `Museum ➜ <category>`, `(n/m) Museum ➜ <category>`; gray dye = not donated, lime dye = donated but retrieved | `MUSEUM_<CATEGORY>` | yes, merged per item id across pages (one container per category: the page content depends on the sort); a lime dye removes the stored item whose name contains its name; retrieved items count where they are; armor set icons are skipped (TODO: expand to pieces) |
| Personal vault | `Personal Vault` (not in a dump yet) | `PERSONAL_VAULT` | yes |
| Quiver | `Quiver` | `QUIVER` | yes |
| Banks | banker menus `Bank` (`Balance:` on the Co-op / Personal Bank Account icons), `Co-op Bank Account`, `Personal Bank Account`, `Bank Account` (`Current balance:`): exact, source `MENU`; else tab list Profile widget `Bank: <co-op> / <personal>` (one balance: profile bank), `BankTabLine` | scalars `BANK_COOP`, `BANK_PERSONAL` | yes; the tab line every 30 s, source `TAB_LIST`; the game may round it (`1B`, `250.5M`: approximate) or show it in full (exact); a rounded tab value does not replace a menu value it is a rounding of; a co-op balance shown as `...` is skipped; SkyBlockAPI (Custom Scoreboard) reads the same line, no mod has a more exact value |
| Fishing bag, potion bag | `Potion Bag` (dump), `Fishing Bag` (assumed, not in a dump yet), optional `(n/m)` | `FISHING_BAG_<n>`, `POTION_BAG_<n>` | yes, every item with a SkyBlock id |
| Essence | `Your <Type> Essence: n` in menus whose title contains `Essence` (Essence Guide: all types; essence shops: one), and the tab list Essence widget if shown (`EssenceReadings`) | `ESSENCE`, items `ESSENCE_<TYPE>` | yes; types not shown keep their amount (`NetworthEssence`) |
| Sack of Sacks, Runes Sack | Sack of Sacks lists the sacks, not their content (read from each sack's menu); Runes Sack: runes without SkyBlock id, lore `I: n/64`, `II: ...`, `III: ...` | `SACK_OF_SACKS`, `SACK_RUNES` | **no**: Sack of Sacks never (no content); Runes Sack TODO (rune names don't map to ids: `Blood Rune` = `BLOOD_2`) |

**Container keys** are persisted. Page and slot numbers in them are 1-based and taken as they appear in the game's
title: `Ender Chest (3/9)` = `ENDER_CHEST_3`, `... Backpack (Slot #5)` = `BACKPACK_5`, `(2/3) Armor Sets` =
`WARDROBE_2`; a paged menu whose title shows no page number (single page) is page 1 (`PETS_1`, `ACCESSORY_BAG_1`).

**Sack chat deltas.** `SackItemsAddedEvent` / `SackItemsRemovedEvent` (`SackTracker`) change the count of the sack
item with the same name in the sack whose title is (or ends with) the sack named in chat, only if that sack has a
menu reading older than the message's window (a newer menu count may already include it). The "last seen" stays the
menu's; `source` becomes `CHAT_DELTA`. Items without a baseline are not invented. Gemstone deltas are skipped (TODO).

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

**Identity** (persisted: the backend's rows and the mod's sent set are keyed by it; at most 64 chars,
`NetworthIdentity`): with a SkyBlock uuid, `u:` + the first 16 hex chars of SHA-256(`<account uuid>|<item uuid>`, both
lower case); raw item uuids never leave the client. Without one: `s:<container>|<itemId>|<variant>`, where
`<container>` is the first 8 hex chars of SHA-256(container key) (long sack keys would not fit) and `<variant>` the
first 8 hex chars of SHA-256 of the item's custom data in a canonical form (keys sorted; `""` hashes for none, sacks
use none). Identical stacks in one container share the identity and are sent as one item with the summed count and
value. An item id too long to fit is replaced by `#` + the first 16 hex chars of its SHA-256.

**Item list: full once, then changes.** The mod diffs against the last *sent* set. Every reading that sends anything
ends with a `networth.reading` marker (`seq` +1 per account and profile, `base` = previous sent seq, absent for a
full list; `full` = `true` for a full list), also when it has no item changes (`changes` 0). A full list sends every
item as `ADD`; when its marker arrives, the backend deletes the profile's rows whose `last_seq` is not the marker's
seq (T079 checks `!=`, not `<`). A full list is sent the first time, after any local gap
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
| GET | `/prices/catalog` | - | `NetworthCatalogResponse`: per item (`NetworthCatalogItem`, Hypixel's items resource 1:1) category, NPC sell price, soulbound (+ `SOLO`/`COOP`), name, tier, gemstone slots with unlock costs (`NetworthGemstoneSlot`), upgrade costs per star, prestige (`NetworthPrestige`: item id + costs); every cost is a `NetworthItemCost` (`ESSENCE`/`ITEM`/`COINS`); absent values `null`; same caching |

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
- **Migrations:** `V6` is the `prices` feature (N6, below), `V7` this one.

## Price feed (backend)

Backend feature `prices` (hexagon, [backend.md](backend.md)), table `price_feed` (Flyway V6): one row per feed with
the last good download, gzipped, its `ETag` and `fetched_at`.

| Feed | Source | Interval | Accepted when |
|---|---|---|---|
| `market` | SkyHelper's `pricesV2.json` (GitHub `SkyHelperBot/Prices`) | 5 min (`skysens.prices.market-interval`) | a flat JSON object `id -> number`, at least 5,000 entries, every price finite and not negative |
| `catalog` | Hypixel's `/v2/resources/skyblock/items`, **no key** | 1 h (`skysens.prices.catalog-interval`) | `success: true`, at least 2,000 items |

- **A broken download never replaces a good copy.** A failed or refused download keeps the served copy and is
  retried after a minute; the first failure is logged as a warning, recovery as info.
- **Restarts**: the stored copies are served at once, and a feed is downloaded only when it is older than its
  interval (checked every 30 s).
- **Market body**: re-written from the parsed map (sorted keys, whole numbers without a fraction), so nothing but
  `id -> price` is ever served. **Catalog body**: `NetworthCatalogResponse` with Hypixel's fields 1:1 per item id
  (see the REST table: `NetworthCatalogItem`, `NetworthGemstoneSlot`, `NetworthPrestige`, `NetworthItemCost`); a
  gemstone slot without `costs` is free, `soulboundType` is Hypixel's `SOLO`/`COOP`. Absent values are left out.
- **ETag**: the first 128 bits of the SHA-256 of the content (for the catalog: of the items alone). A download with
  unchanged content keeps the body and the ETag and only moves `fetched_at` (the `X-SkySens-Fetched-At` header), so
  the mod's `If-None-Match` keeps getting 304. The catalog body's `fetchedAt` is the first download of that content.
- **Serving**: gzip as stored (`Content-Encoding: gzip`) when the request accepts it, plain otherwise;
  `Cache-Control: private, no-cache`, `Vary: Accept-Encoding`; 503 `unavailable` (`Retry-After: 60`) until the first
  good download. Login required.
- T063's `progress` feature downloads the same items resource for minions; the two stay separate for now (two keyless
  calls an hour).

## Recorder (T082)

Package `bi/` (`NetworthRecorder`, `NetworthPriceFeed`) with the pure parts in `bi/networth/` (unit tested:
`NetworthInputs`, `Snbt`, `NetworthIdentity`, `NetworthReading`, `NetworthDiff`, `SentState`/`SentStateFile`).

- **When.** Checked every second on the client thread while BI tracks a session: after a store change
  (`NetworthSnapshotChangedEvent`) once nothing changed for 10 s, at most once a minute; every 15 minutes for price
  drift; right after a session starts (so after a profile switch, once the new profile's store is loaded); and once
  more in `BiSessionTracker.end()` before `session.end` (quit, BI off, profile switch, shutdown), while the store is
  still on. On shutdown the game waits up to 1.5 s for that last reading before the queue closes. If the profile
  switch already moved the store to the new profile, the old profile's last reading is skipped (best effort).
- **Where.** The client thread only takes `NetworthSnapshotStore.view()` (an immutable copy, uuid items counted once)
  and the account, session id and backend origin. Everything else runs on the daemon thread "SkySens Networth", one
  reading after another: the four engine runs ({buy order, insta buy} x {all, non-cosmetic}), the diff, the
  `EventValidator` check, queueing (`BiRecorder.enqueue`: straight into `BiQueue`, never `BiSessionCache` or the
  record observers) and the sent set. Events get `profileId` from the view, `island`/`zone` none, `source`
  `skysens`, `occurredAt` = the time the reading was taken.
- **Engine input.** Each `ItemSnapshot` becomes an `NwItem`: the custom data SNBT read into a plain tree (`Snbt`;
  an `ExtraAttributes` wrapper is unwrapped), lore = the soulbound line if flagged plus the last lore line (all the
  engine reads), sacks as basic items (id x count). Purse (and banks, once read) as coins. `new_year_cake_bag_data` is
  not decoded yet (cake bags are valued without their cakes).
- **Waits for prices.** A reading needs the bazaar, SkyHelper's prices or the lowest BIN, and the catalog (after 10
  minutes without a catalog it runs without one). Otherwise it is retried a minute later. The prices are fetched on
  `SkysensBackend`'s worker thread (every 30 s it checks what is due, only while BI tracks), never on the reading
  thread, so a slow download can't hold up the last reading of a session.
- **What is sent** (`NetworthDiff`), in order: category totals, containers, item changes, marker (whenever the reading
  sends anything and the store has a container; before the first full list there is no baseline).
  - Category totals: all four types of a category together when any of its 8 numbers moved by 0.5 % or 100k coins,
    or after 6 hours (the backend takes the newest event per type, so the four must not drift apart). Purse and banks
    only `networth.value`. A category that disappeared is recorded once as 0. Attributes on `networth.value`:
    `items`, `unpriced`, `lastSeen`, and `reading` when the reading sent a marker.
  - `networth.container`: when its content changed, else when it was read again and the last one is an hour old;
    `amount` = stacks, `coins` = buy order value.
  - Items: `ADD`/`REMOVE` by identity, `UPDATE` when count, container, name, a flag or the pet level changed, or a
    value moved by at least 5 % and 10k coins against the value last *sent*. Every value attribute is sent (`nc` and
    `ncib` too, 0 for a cosmetic item, which the backend would otherwise take as the full value). Numbers are plain
    decimals with at most 2 places; `reading`, `seq`, `base` and `lvl` plain integers.
  - No item list while the store has no container at all (an empty full list would empty the backend's set).
  - A full list also re-sends every category and container (a new backend or a queue gap may lack them).
- **Full list** when: nothing was sent for this profile (no or a damaged sent file, "Delete my data"), the backend
  origin differs from the one the last list went to, the upload queue dropped segments after the last full list
  (`BiQueue.droppedSegments()`, noted in `queue-gap.txt`), or 7 days passed. The seq of a fresh baseline is the
  reading time in epoch seconds, not 1, so it can't collide with rows of an older reading 1 still on the backend.
  The account needs no check: the sent file is per account.
- **Sent set** `config/skysens/networth/<account>/<profile>.sent.json.gz`: written after the reading's events were
  queued. If an item or marker event fails `EventValidator`, the reading sends nothing (a missing item event would
  leave the backend's set wrong without a gap); other invalid events are skipped and logged once.

## Prices (mod)

In order: bazaar items by the price mode (as T072: buy order = highest buy order, insta buy = lowest sell offer);
everything else SkyHelper's price from the backend feed (or the cached copy); then our existing lowest BIN; then the
NPC sell price from the catalog; else 0 and `unpriced`. The mode only matters for bazaar items.

The first three are one `PriceBook` (`NetworthPriceBook`, one per mode; the mod supplies the three sources). The NPC
sell price is **not** in that book: SkyHelper's rules use "has a price" as a signal (prestige expansion, fragged
starred items, skins, Midas weapons), so the engine uses the catalog's NPC sell price only for an item's base when
nothing else priced it (`npcPriced`), and marks the item `unpriced` when that is missing too.

Sources (`bi/NetworthPriceFeed`, on `SkysensBackend`'s worker thread, only while BI tracks): `GET /prices/market` every 5
minutes and `GET /prices/catalog` every hour with the shared backend login, `Accept-Encoding: gzip` and
`If-None-Match` (ETag kept in memory, so the first request after a game start downloads once); a failure is retried
after a minute (or `Retry-After`) and the last copy stays in use. Both bodies are cached in
`config/skysens/networth/prices.json.gz` / `catalog.json.gz` and read from there first. The bazaar is
`skyblock/price/BazaarOrderBook` (moved from `features/bazaar/`, fetched every 5 minutes). The lowest BIN comes from
`ItemPriceService.getLowestBin` (EliteSkyblock, NEU ids, without the soulbound-is-0 rule of `getPriceById`); SkyHelper
ids are mapped to NEU ids for it: `LVL_<n>_<TIER>_<PET>` to `<PET>;<tier index>` (one price per rarity),
`RUNE_<TYPE>_<n>` to `<TYPE>_RUNE;<n>`, `ENCHANTMENT_<NAME>_<n>` to `<NAME>;<n>`.

## Valuation engine (`shared/.../networth`, T077)

A Java port of [SkyHelper-Networth](https://github.com/Altpapier/SkyHelper-Networth) (MIT, ported at commit
`2d01661`), pure Java, no Minecraft types. One Java class per SkyHelper module with the same name, so upstream changes
can be followed file by file; each ported file has a header naming its source. License notice:
`shared/src/main/resources/META-INF/licenses/SkyHelper-Networth-LICENSE` (shaded into the mod jar) and
`licenses/THIRD_PARTY_LICENSES.md`.

| Package | Content |
|---|---|
| `model` | `NwItem` (input), `NetworthInput`, `ItemValue`, `Calculation`, `CategoryValue`, `NetworthResult` |
| `price` | `PriceBook`, `BazaarPrices`, `NetworthPriceBook` (bazaar by mode, market, lowest BIN), `PriceSource` |
| `catalog` | `ItemCatalog`, `CatalogItem`, `ItemCost`, `GemstoneSlot`: what the rules need of Hypixel's items resource; `CatalogItems.fromFeed` builds it from the backend's catalog feed |
| `calculator` | `ProfileNetworthCalculator` (entry point), `ItemNetworthCalculator` (picks the calculator), `SkyBlockItem`/`SkyBlockItemNetworthCalculator`, `Pet`/`PetNetworthCalculator`, `BasicItemNetworthCalculator`, `EssenceStarCosts`, `Handlers` (order) |
| `calculator/handlers` | The 36 item handlers and 4 pet handlers, in SkyHelper's order |
| `constants` | `ApplicationWorth`, `MiscConstants`, `PetConstants`, `Prestiges`, `Reforges` |
| `util` | `Js` (JavaScript value semantics the rules rely on), `Json` (for `petInfo`) |

Use: `new ProfileNetworthCalculator(catalog).calculate(input, priceBook, nonCosmetic)`, four times per reading. Stateless
and thread-safe; a broken item becomes an unpriced item, never an exception.

**Input (`NwItem`).** Hypixel id, count, display name and lore (formatting codes allowed), the `ExtraAttributes`
tree as plain Java values (`LinkedHashMap` in NBT order, `Long`/`Double`/`String`/`Boolean`/`List`/`Map`), and an
opaque `identity` that comes back on the result. The calculator is picked by shape: `petInfo` (map or the JSON string
from the NBT) is a pet; no attributes is a basic id x count item (sacks, essence); anything else a SkyBlock item. The
mod must decode `new_year_cake_bag_data` into `new_year_cake_bag_years` itself (no NBT reader in shared).

**Differences to SkyHelper, on purpose:** items are not stacked (the recorder diffs per item identity); unpriced items
stay in the list with value 0 and `unpriced`; the NPC fallback above; no Hypixel profile API parsing. SkyHelper has no
uuid duplicate pass: removing an item seen in two containers is the snapshot store's job (N2). Kept: per-category
totals and soulbound parts (`soulboundValue` = the whole price of a soulbound item, else the soulbound portion such as
a museum-donated rod part), purse and banks as coins, and the profile-wide dedupe of `SAFARI_BELT` modifiers. Kept
as SkyHelper does it: in the all run an item priced by its skin (`<ID>_SKINNED_<SKIN>`) gets `cosmetic = true`; the
non-cosmetic run is a second run that drops cosmetic items, dyes, runes and skins, but keeps skinned pets at their
unskinned price.

**Tests** (`shared/src/test/.../networth`): SkyHelper's own handler test tables for all 40 handlers, replayed against
the port (`skyhelper-handler-cases.json`); their constants (`skyhelper-constants.json`); a hand-made profile valued by
their `ProfileNetworthCalculator` once, compared in both runs (`skyhelper-profile.json`); plus the SkySens additions.
After porting a newer upstream commit, regenerate the three fixtures with `scripts/skyhelper-networth/` (Node.js and a
clone of their repository, nothing is fetched) and update the commit in the file headers.

## Hypixel rules

Read-only: only menus the player opened, their own inventory, the sidebar, the tab list and chat; the mod never opens
a menu, clicks, pages or sends a command to refresh a container. The tracker uses no player data from the Hypixel
API; its only Hypixel HTTP data are the public keyless bazaar and items resources. The Networth (API) view reads the
profile API on demand through the backend's key and keeps nothing (Hypixel's policy: no history from API data). Own data only, co-op data only through the
existing grants.

## Networth (API) view (T085)

A sub-view of the Networth tab ("Tracked | Networth (API)"): the networth computed **now** from the Hypixel profile
API, like SkyCrypt, next to what the tracker recorded, per category, so gaps in the recording show at once.

**Policy.** Hypixel's API policy forbids building a history from API data. Nothing of it is stored: no table, no
event, no log line with a value; the mod only draws it and never hands it to the recorder or the upload queue. The
backend keeps the computed numbers (never the raw answer) in memory for 2 minutes.

**Backend** (`networth`, endpoint `GET /networth/hypixel?profile=<id>`, `NetworthApiResponse`):

- `HypixelNetworthService` answers from memory when the profile was computed within `ttl` (2 min) and Hypixel lists
  the caller on it; else it starts a fetch on a small pool (2 threads) and answers `PENDING` with `retryAfter`; the mod
  polls. One fetch per profile at a time (single flight), and co-op members reuse it (values are kept per profile with
  every current member). A failure is answered for at least `failure-hold` (10 s) or Hypixel's retry time.
- **Requests**: `GET /v2/skyblock/profiles?uuid=<caller>` (only the caller's own profiles), then
  `/v2/skyblock/museum?profile=<id>`. Both go through progress's `FetchHypixelDataUseCase`, which takes them from the
  **same `HypixelGate`** as collections and minions (one key, one 80 % share, the same pauses after 429, 403 and
  errors). Without budget for the museum, MUSEUM is `NOT_FETCHED`. Prices are checked first, so a fetch never costs
  budget for nothing (`NO_PRICES` while the price feeds aren't loaded).
- **Limits**: 5 fetch starts and 300 calls per player and 10 minutes (`skysens.networth.hypixel.*`, see
  [testing.md](../testing.md#backend-configuration)).
- **Mapping** (`networth.domain.api`, pure Java, unit tested with constructed fixtures `hypixel/networth-*.json` whose
  item data the test encodes as Hypixel does): `Nbt` reads base64 gzipped NBT (as SkyHelper's `decodeNbtData`);
  `ApiProfileMapper` follows SkyHelper-Networth's `parseItems.js` and `ProfileNetworthCalculator` at the pinned commit:

  | API | Category |
  |---|---|
  | `inventory.inv_contents`, `inv_armor`, `ender_chest_contents`, `personal_vault_contents` | INVENTORY, ARMOR, ENDER_CHEST, PERSONAL_VAULT |
  | `inventory.equipment_contents` + `loadout.equipment.*` | EQUIPMENT |
  | `loadout.armor.*` (else `inventory.wardrobe_contents`) | WARDROBE |
  | `inventory.backpack_contents.*` + `backpack_icons.*` | BACKPACKS |
  | `inventory.bag_contents.talisman_bag / quiver / fishing_bag / potion_bag` | ACCESSORIES, QUIVER, FISHING_BAG, POTION_BAG |
  | `inventory.sacks_counts` (or `sacks_counts`) as basic items, `bag_contents.sacks_bag` | SACKS |
  | `pets_data.pets` (as `petInfo`) | PETS |
  | `currencies.essence` (`ESSENCE_<TYPE>` basic items) | ESSENCE |
  | `currencies.coin_purse`, `profile.bank_account`, profile `banking.balance` | PURSE, BANK_PERSONAL, BANK_COOP |
  | museum `members.<uuid>.items` (not borrowed) + `special` | MUSEUM |
  | `shared_inventory.candy_inventory_contents / carnival_mask_inventory_contents`, farming and hunting toolkits | OTHER (API view only, not tracked) |

  Cake bags are decoded into `new_year_cake_bag_years`. A section the member's API settings hide is missing from the
  answer: its categories are `API_OFF` (shown as "API off", never as 0). `ApiValuation` runs the engine four times
  ({buy order, insta buy} x {all, non-cosmetic}) and gives the tracker's 8 numbers per category.
- **Prices**: the `prices` feature's market and catalog feeds (parsed once per ETag) and Hypixel's public bazaar
  (`/v2/skyblock/bazaar`, no key, reused 5 minutes) for the buy order / insta buy switch. No lowest-BIN fallback
  (SkyHelper's market covers auction items).
- **Co-op** (PO 2026-12-08): every current member's API values are shown to every member of the profile (Hypixel's
  API shows them to anyone). The comparison with the tracker (tracked column, gap, hints) for another member only if
  they share the profile with the caller (co-op grants; `shared` in the answer); the caller's own always. Every
  member's categories include BANK_COOP; a co-op sum counts it once.
- **Rows and pets**: every category the API can show is in the answer (PURSE, both banks, inventory sections incl.
  fishing/potion bag, quiver, personal vault, sacks with the sack of sacks contents, pets, essence, museum), `API_OFF`
  or `NOT_FETCHED` when there is no value, never a silent 0. Each member also gets their pets
  (`NetworthApiPetDto`: type, name, rarity, level, held item, skin, active, the four values), most valuable first.
- **States**: `READY`, `PENDING`, `UNAVAILABLE` with `DISABLED` (no key), `KEY_INVALID`, `THROTTLED`, `DOWN`,
  `NO_PRICES`, `NOT_FOUND` (Hypixel doesn't list the caller on the profile), `ERROR`.
- `DELETE /me/data` drops what is in memory for profiles the player is on.

**Mod** (`features/bi/dashboard/NetworthApiView`): `BiQueryService.networthHypixel` (not cached in the mod) plus the
tracked `/networth/latest` for the same member. Skeleton cards while `PENDING`; KPIs (API, tracked, not tracked, age
of Hypixel's data); a table per category (API, tracked, gap) with the price, cosmetics and soulbound switches and the
member selector of the tab; every category is a row ("API off" / "not fetched" instead of a value when there is
none); a hint per category the tracker is far behind (at least 1M coins and 10 %: "open your accessory bag", ...);
the pets (level, held item, skin, value) of the selected member(s). Tracked, gap and hints only for you and members
who share with you; with "all members", a members table (API networth of everyone, tracked of those who share) and,
when not everyone shares, an extra "API (sharing)" column that the gap is computed from. Transient failures (`THROTTLED`, `DOWN`,
`NO_PRICES`) are asked again after `retryAfter`.

## Tickets

N0 contract (T075, this page), N1 engine in `shared/networth`, N2 readers and store, N2a menu dump command, N3 mod
recorder (T082), N4 backend `networth` feature (Flyway V7), N5 Networth tab, N6 backend `prices` feature (Flyway V6). The
full design is `T074-design.md` in the (private) ticket repository.
