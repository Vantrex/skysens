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

## Container readers and snapshot store (T080)

Package `skyblock/networth/` (mod). Read-only: the readers never click, page or open anything.

| Class | Role |
|---|---|
| `ContainerReader` (`AfterTickFeature`, registered in `FeatureService`) | Every 5 ticks: the open menu, if `NetworthMenus` knows its title. Stored once the same content was seen on two polls in a row and the menu's frame has loaded (storage: top row; wardrobe: selector row), and again after each change. Every 30 s: player inventory, armor and the purse (sidebar), not within 5 s of joining or a server switch. Nothing in the Rift (own inventory, armor and equipment). Applies sack chat deltas |
| `NetworthMenus` (pure, tested) | Title -> `ContainerKind` + container key; which slots hold items. Only items with a SkyBlock id count (pets: `petInfo`); glass panes, buttons and the SkyBlock menu star don't |
| `ContainerKind` (persisted names) | Kind, its `NetworthCategories` category and whether it is read yet (`isActive`) |
| `ItemSnapshot`, `ContainerSnapshot`, `ScalarReading` | What is kept: Hypixel id, name, count, custom data as SNBT, SkyBlock uuid, soulbound / co-op soulbound lore flags, last lore line; per container `readAt` ("last seen") and `source` |
| `NetworthSnapshotStore` | Per account + profile, `config/skysens/networth/<playerUuid>/<profileId>.json.gz` (`SnapshotFile`, gzipped JSON, written atomically on the "SkySens Networth Store" thread, debounced 30 s, immediately on a profile switch, BI off and quit; a damaged file becomes `.broken-<millis>`). `view()` gives the containers with uuid items counted once (`SnapshotDedupe`: newest reading wins). Fires `NetworthSnapshotChangedEvent` when a container's content changed |

**Only while BI tracks.** `BiSessionTracker` turns the store on with `session.start` and off with `session.end`
(BI off, quit, profile switch, shutdown); off saves and unloads it and nothing is read. Readings wait until the
profile id is known (the design's in-memory hold before that was not needed). "Delete my data" deletes the account's
directory (`BiUploader`, after the queue purge). The store is never uploaded.

| Container | Title (from other mods' sources, to confirm with dumps) | Key | Read |
|---|---|---|---|
| Inventory, armor | player inventory 0-35, armor slots | `INVENTORY`, `ARMOR` | yes, every 30 s; skips the SkyBlock menu and the quiver's arrow item (`quiver_arrow`) |
| Purse | sidebar (`PurseParser`) | scalar `PURSE` | yes, every 30 s |
| Equipment | `Your Equipment and Stats` / `Stats & Equipment`, slots 10, 19, 28, 37 | `EQUIPMENT` | yes |
| Ender chest | `Ender Chest (n/m)`, content from slot 9 | `ENDER_CHEST_<n>` | yes |
| Backpacks | `<Type> Backpack (Slot #n)` (optional `✦`), content from slot 9 | `BACKPACK_<n>` | yes; the `Storage` overview is not read |
| Wardrobe | `(n/m) Armor Sets`, armor in slots 0-35, selector row 36-44 | `WARDROBE_<n>` | yes; the worn set is deduped by uuid |
| Pets | `Pets`, `(n/m) Pets`, `Pets (n/m)`; slots 10-43 without the side columns | `PETS_<n>` | yes; a search view (`Pets: "..."`) is never stored |
| Accessory bag | `Accessory Bag`, `(n/m) Accessory Bag`, `Accessory Bag (n/m)` | `ACCESSORY_BAG_<n>` | yes |
| Sacks | `<name> Sack`, lore `Stored: n/...`; Gemstones Sack: `Rough:`/`Flawed:`/`Fine:` lines, one entry per quality | `SACK_<NAME>` | yes, plus chat deltas (below) |
| Museum | `Museum ➜ <category>`; gray dye = not donated, lime dye = donated but retrieved | `MUSEUM_<CATEGORY>` | yes, merged per item id across pages (titles have no page number); a lime dye removes the stored item whose name contains its name; retrieved items count where they are |
| Personal vault | `Personal Vault` | `PERSONAL_VAULT` | yes |
| Quiver | `Quiver` | `QUIVER` | yes |
| Banks | banker menu, tab list Profile widget | `BANK_COOP`, `BANK_PERSONAL` | **no** (TODO, format unknown) |
| Fishing bag, potion bag | `Fishing Bag`, `Potion Bag` (guessed) | `FISHING_BAG_<n>`, `POTION_BAG_<n>` | **no** (TODO) |
| Essence | tab widget or `/essence` | `ESSENCE` | **no** (TODO, no exact amounts known) |
| Sack of Sacks, Runes Sack | | `SACK_OF_SACKS`, `SACK_RUNES` | **no** (TODO); museum armor set icons are skipped (TODO: expand to pieces) |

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
| GET | `/networth/latest` | `profile` (required), `member`, `to` | `NetworthLatestResponse`: per category the 8 numbers (`NetworthValues`), containers with `lastSeen`, `syncState`, totals; with `member=ALL` per-member totals |
| GET | `/networth/series` | `profile`, `member`, `from`, `to`, `bucket`, `tz` | `NetworthSeriesResponse`: per bucket and category the 8 numbers at the end of the bucket (carried forward) |
| GET | `/networth/items` | `profile`, `member`, `mode` (`BO`/`IB`), `nonCosmetic`, `noSoulbound`, `container`, `limit` (at most 500), `offset` | `NetworthItemsResponse`: current item set sorted by the selected value, plus the unpriced items |
| GET | `/prices/market` | - | Flat JSON `id -> price` (SkyHelper's `pricesV2.json`), gzip, `ETag` / `If-None-Match` (304), `X-SkySens-Fetched-At` |
| GET | `/prices/catalog` | - | `NetworthCatalogResponse`: per item category, NPC sell price, soulbound, gemstone slots, upgrade costs, prestige; same caching |

**Co-op total:** the sum over the resolved owners, except `BANK_COOP`, which is one balance per profile (the newest
reading of any resolved owner).

The price feeds are authenticated and not under `/public`: SkyHelper's list has no license file, so it is served only
to our own logged-in players.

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
