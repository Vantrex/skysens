# Patch radar (T087)

Tells players as soon as the Hypixel Team posts SkyBlock alpha or patch notes, which items a note names and what they
cost now, so they can act before the release. **Suggestions only**: nothing is bought, sold or ordered for the player;
every order is placed by the player (Hypixel rules).

## Sources

| Source | Feed | Notes |
|---|---|---|
| `ALPHA` | `https://hypixel.net/skyblock-alpha/index.rss` | Also has players' threads: only `dc:creator` = `Hypixel Team` is kept |
| `LIVE` | `https://hypixel.net/forums/skyblock-patch-notes.158/index.rss` | Only Hypixel Team posts today; filtered the same way |

XenForo feeds advertise no WebSub hub (only `rel="self"`), so "subscribing" is polling. The forum sends
`Last-Modified` (no `ETag`) and answers `If-Modified-Since` with 304. Both feeds cut the post off after a few lines
("Read more"), so the backend reads each new thread page once (the first `article.message--post`, its
`.message-body .bbWrapper`).

## Backend (`patchradar`)

Hexagon as in [backend.md](backend.md). One fetch for all users; no player ever makes a forum request.

- **Polling** (`PatchRadarService`, scheduler every 5 s, `skysens.patch-radar.*`): each feed every `interval` (3 min)
  with `If-Modified-Since`. A failure doubles the wait up to `max-backoff` (30 min); the first failure is logged as a
  warning, recovery as info. `User-Agent`: `SkySens-Backend/1.0 (...; +https://github.com/Vantrex/skysens)`.
  Redirects are not followed; answers over 4 MB are refused.
- **A page that isn't what we expect is a failure, never "nothing new"**: a feed body that is not `<rss><channel>`
  (a Cloudflare challenge, an error page), a thread page without a first post, or a first post not by the Hypixel Team.
- **Thread pages**: new Hypixel Team threads are queued and read one at a time, at least `thread-gap` (10 s) apart,
  newest first (the first start after the deploy reads about 25 pages in a few minutes). Only
  `https://hypixel.net/threads/...` links are fetched. A failing page is retried after 1, 2 minutes; after 3 failures
  the note is stored from the feed's cut-off copy with `complete = false`, and its page is asked again every
  `incomplete-retry` (1 h) while the feed still lists it.
- **Lines** (`PostHtml`, jsoup): one line per `li` with its own text (nested lists are their own lines with a higher
  `depth`), the section from the nearest heading before it ("➥ Changes" -> "Changes"). A post without lists becomes one
  line per paragraph. At most 500 lines of 1,000 characters.
- **Item matching** (`domain/ItemMatcher`, pure Java): the names of Hypixel's items resource, taken from the `prices`
  feature's stored catalog feed (all items, with names). Words are compared at word boundaries; at each word the
  longest name wins ("Enchanted Copper Block", not also "Copper"); the last word may be plural, a trailing `'s` is
  dropped. Words the name capitalises must be capitalised in the text ("Mining Island" yes, "mining islands" no).
  One-word names match only written exactly as named, not as the first word of a line, and only from 4 letters;
  `PET`, `UNIQUE_RUNE` and `*_COLLECTION` are never matched. A name shared by several ids gives the id that is the
  name itself (`GREATER_BACKPACK`), else all (at most 5).
- **Matched again** whenever the catalog's ETag changes (and once after every start): alpha notes name items that
  don't exist yet, so a note gains its items when Hypixel releases them.
- **Table** `patch_note` (Flyway V8): `thread_id` (PK), `source`, `title`, `url`, `published_at`, `fetched_at`,
  `complete`, `lines` (JSONB `{ "v": 1, "lines": [ { "s": section, "d": depth, "t": text, "i": [ids] } ] }`). Public
  forum data, no player data, kept. Only the poller writes (JPA `save`).
- **API** `GET /api/v1/public/patch-notes?limit=` (default 20, at most 50), **public** (no login, PO decision):
  `PatchNotesResponse` (notes newest first, `PatchNoteDto` / `PatchNoteLineDto` / `PatchSuggestionDto`, plus
  `itemNames` id -> name). Rate limited per client address (`requests-per-minute`, 30; 429 with `Retry-After`).
  Strong `ETag` over notes, items and suggestions, `If-None-Match` -> 304, `Cache-Control: public, max-age=30`.
  The price table in the dashboard is the mod's own; only the suggestions carry backend bazaar prices.

## Suggestions

Order suggestions only: nothing is ever bought, sold or placed for the player.

- **Direction rules** (`domain/SuggestionRules`): regular expressions over a line's text, applied to the items
  matched in that line (all of them, or only those after / before the phrase). Examples: "no longer requires X" -> X
  down (0.7) and the crafted item down (0.5); "removed from <source>" / "no longer drops" -> up; "reduced the drop
  chance" -> up; "increased drop rates" / "added X as a reward" / "added to the Bazaar" -> down; "reduced the cost" ->
  down; NPC price raised / lowered -> up / down; new recipe ingredients ("recipe of Y to 64x X") -> X up. Lines without
  such wording give nothing (a bug fix is not a signal).
- **Per note** the signals of one item are combined (1 - product of (1 - c), at most 0.9); an item with both up and
  down is dropped. Alpha notes count 0.8 times (they can still change).
- **Orders** (`domain/Suggestions`) only for bazaar products traded for at least `min-weekly-coins` (10M, configurable) per week on
  the thinner side (`quick_status` moving week x insta-sell): up -> buy order 0.1 above the highest buy order; down ->
  sell now (insta-sell) when the spread is at most 5 %, else a sell offer 0.1 under the lowest offer. Most confident
  first.
- **Bazaar** (`adapter/out/hypixel/HypixelMarketClient`): Hypixel's keyless `/v2/skyblock/bazaar` (no API key),
  loaded by the poller only while notes are being read (last 10 min) or a note is pushed, at most every `bazaar-ttl`
  (5 min), a minute after a failure; the last copy stays in use.

## Push

A plain WebSocket (no STOMP) at `/api/v1/push` (`ApiPaths.PUSH`), backend package `push` (generic, other features
can broadcast too).

- **Login**: the shared backend login's bearer token on the handshake (`Authorization` header). The bearer token
  filter refuses the upgrade (401) without a valid one; `PushHandshakeInterceptor` copies the player into the session.
- **Messages**: JSON text frames, `{"type": ...}`. Today only `PatchNotePush` (`type: "patch_note"`, the note with
  its suggestions and `itemNames`), sent once when a note is first stored (complete or, after 3 failed reads,
  incomplete), and only if it was published at most a day before it was read (so a first start with an empty table
  pushes nothing old). Best effort: a mod that was offline catches up by fetching the notes when it connects.
- **Limits** (`skysens.push.*`, `WebSocketPushChannel`): 2 connections per player (a third closes the oldest, 4002),
  5000 in total (more closed with 1013), sends with a 10 s / 1 MiB limit (a slow client is closed, never waited for),
  a ping every 30 s (pings and closes also on the sender threads), closed after 1 h with 4001 so the mod reconnects with a fresh token.
- **Mod** (`backend/BackendPush`, JDK `java.net.http.WebSocket`): one connection for the whole mod, open while a
  feature keeps it open (the patch radar: while in a world), closed after a minute without. Reconnect after 5 s,
  doubling to 5 min with jitter (4001: at once); nothing heard for 90 s counts as dead. On every (re)connect the patch
  radar fetches the notes; while the channel is down it fetches every 10 min.
- **Proxy**: Apache tunnels it with `ProxyPass /api/v1/push ws://...` (`mod_proxy_wstunnel`) (`deploy/apache`, see
  [hosting.md](../hosting.md)).
- Tests: `WebSocketPushChannelTest` (limits, ping, age, failing sends, mocked sessions), `PushWebSocketServerTest`
  (embedded Tomcat and the JDK client, like the mod; a Spring Boot test, so locally it runs only with Docker or
  `CI=1`).
- Tests: `ForumParsingTest` and `ForumHttpClientTest` with the fixtures in `src/test/resources/patchradar/` (see its
  README: Hypixel Team posts only, player entries constructed), `ItemMatcherTest`, `PatchRadarServiceTest` (fakes:
  conditional requests, backoff, one page per gap, incomplete notes, re-matching), `SuggestionRulesTest`, `PatchNotesApiTest` (database).
  Tests never poll (`skysens.patch-radar.enabled: false`).

## Mod

- `skyblock/patchnotes/PatchNotesFeed`: `GET /public/patch-notes?limit=50` (no login) on `SkysensBackend`'s worker
  with `If-None-Match`; at most one request at a time, at most every 30 s (a minute after a failure). Pushed notes are
  merged in at once. Memory only.
- `features/patchradar/PatchRadarFeature` (alert, category "Patch Radar"): while in a world and enabled, keeps the
  push channel open (above); fetches on entering a world, on every (re)connect and every 10 min while it is down. Notes with a thread id above the newest one seen are announced, oldest first; more than 3 at once become
  one summary line. The newest id seen is stored in `SimpleKeyValueRepository` under `patchRadar.lastSeenThread`; the
  very first answer only sets it (no alerts about old notes after installing). Chat line: "New alpha patch notes:
  <title> (N items) [N ideas] [Open thread] [Patch radar]" (hover on the ideas: the top 5 suggestions; open-URL for
  hypixel.net threads only; the others run `/skysens bi patchradar`). And a title (style option, default both).
- Dashboard tab "Patch radar" (`features/bi/dashboard/PatchRadarTab`, also with BI off): filter (All / Alpha /
  Patch notes), the 12 newest notes, Newer / Older / Open thread (Minecraft's link confirmation), per note the items
  named with insta-buy (lowest sell offer), insta-sell (highest buy order) from `ItemPriceService.getBazaarQuote`, else
  the lowest BIN, the order suggestions (move, confidence, order, price, weekly volume, why) and the lines naming items. Opened from the alert, `/skysens bi patchradar` or the option's button.

### Options (`patchRadarCategory`, persisted keys)

| Option | Key | Default |
|---|---|---|
| Patch radar alerts | `enabled` | on |
| Alpha notes | `alphaNotes` | on |
| Patch notes | `liveNotes` | on |
| Alert style | `alertStyle` (`CHAT`, `TITLE`, `BOTH`) | `BOTH` |

## Not in the MVP

A recipe graph (indirect effects), personalised suggestions from the tracker, Claude API classification, price history
and backtest, release reminders, Discord webhook, a clickable `/bz` per item.

Known gaps: a one-word item name as the first word of a bullet ("Hologram now ...") is not matched; edits of a post
after it was read are not picked up; headings written as bold text instead of `h1`-`h6` give no section.
