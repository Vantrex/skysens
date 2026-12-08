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
- **API** `GET /api/v1/patch-notes?limit=` (default 20, at most 50), login required: `PatchNotesResponse` (notes newest
  first, `PatchNoteDto` / `PatchNoteLineDto`, plus `itemNames` id -> name). Strong `ETag` over the content,
  `If-None-Match` -> 304, `Cache-Control: private, no-cache`. No prices: the mod prices items itself.
- Tests: `ForumParsingTest` and `ForumHttpClientTest` with the fixtures in `src/test/resources/patchradar/` (see its
  README: Hypixel Team posts only, player entries constructed), `ItemMatcherTest`, `PatchRadarServiceTest` (fakes:
  conditional requests, backoff, one page per gap, incomplete notes, re-matching), `PatchNotesApiTest` (database).
  Tests never poll (`skysens.patch-radar.enabled: false`).

## Mod

- `skyblock/patchnotes/PatchNotesFeed`: `GET /patch-notes?limit=50` on `SkysensBackend`'s worker with the shared
  login and `If-None-Match`; at most one request at a time, at most every 30 s (a minute after a failure). Memory only.
- `features/patchradar/PatchRadarFeature` (alert, category "Patch Radar"): while in a world and enabled, asks every
  3 minutes. Notes with a thread id above the newest one seen are announced, oldest first; more than 3 at once become
  one summary line. The newest id seen is stored in `SimpleKeyValueRepository` under `patchRadar.lastSeenThread`; the
  very first answer only sets it (no alerts about old notes after installing). Chat line: "New alpha patch notes:
  <title> (N items) [Open thread] [Patch radar]" (open-URL for hypixel.net threads only, the second runs
  `/skysens bi patchradar`). Or a title (style option).
- Dashboard tab "Patch radar" (`features/bi/dashboard/PatchRadarTab`, also with BI off): filter (All / Alpha /
  Patch notes), the 12 newest notes, Newer / Older / Open thread (Minecraft's link confirmation), per note the items
  named with insta-buy (lowest sell offer), insta-sell (highest buy order) from `ItemPriceService.getBazaarQuote`, else
  the lowest BIN, and the lines naming items. Opened from the alert, `/skysens bi patchradar` or the option's button.

### Options (`patchRadarCategory`, persisted keys)

| Option | Key | Default |
|---|---|---|
| Patch radar alerts | `enabled` | on |
| Alpha notes | `alphaNotes` | on |
| Patch notes | `liveNotes` | on |
| Alert style | `alertStyle` (`CHAT`, `TITLE`, `BOTH`) | `CHAT` |

## Not in the MVP

Direction rules / recipe graph, personalised suggestions from the tracker, Claude API classification, price history
and backtest, release reminders, Discord webhook, a clickable `/bz` per item.

Known gaps: a one-word item name as the first word of a bullet ("Hologram now ...") is not matched; edits of a post
after it was read are not picked up; headings written as bold text instead of `h1`-`h6` give no section.
