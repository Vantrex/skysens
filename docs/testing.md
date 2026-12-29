# Testing changes

A change to the mod is verified by building it and checking it in the game; pure parsers (e.g. `TradeLineParser`) have JUnit tests in `mod/src/test`.
`shared` and `backend` have JUnit tests that `build` runs (the backend's against PostgreSQL in a Testcontainers Docker
container and with a mocked Mojang session server; no test calls Mojang). Without Docker the backend's database tests
are skipped locally ("Docker is not available" in the test report); in CI they always run. See
[architecture/backend.md](architecture/backend.md#tests).

## Build

```bash
sh ./gradlew build
```

It must end with `BUILD SUCCESSFUL`. Gradle needs a JDK 25 in `JAVA_HOME`. It builds all modules (`mod`, `shared`,
`backend`); the mod jar is `mod/build/libs/skysens-<version>.jar`.

## Backend

Needs Docker (Docker Desktop on Windows) for the database:

```bash
sh scripts/dev-postgres.sh          # PostgreSQL 17 on localhost:5432 (database, user, password: skysens)
sh ./gradlew :backend:bootRun
```

Starts on port 8080 with the `local` profile. Check `http://localhost:8080/api/status`.
Stopping Gradle may leave the backend JVM running; stop the process that listens on port 8080.

The database container (`skysens-dev-postgres`, restarts with Docker) keeps its data in the Docker volume
`skysens-dev-postgres-data`. `sh scripts/dev-postgres.sh stop|status|psql` stop it, show it, or open `psql`;
`sh scripts/dev-postgres.sh reset` deletes it with all data (asks first). Another port: `SKYSENS_DEV_DB_PORT` for both
the script and the backend. Before the switch to PostgreSQL the local profile used an H2 file database in
`backend/data/`; that data is not migrated (the file stays there).

Local config and logins:

- Without `skysens.auth.jwt-secret`, the `local` profile generates a secret once and saves it to `backend/data/jwt-secret`
  (gitignored), so tokens stay valid across restarts. Deleting it logs every dev client out.
  The `prod` profile never generates one; it still requires `SKYSENS_JWT_SECRET`.
- Spring Boot loads `config/application*.yml` from the working directory (`backend/` for `bootRun`).
  `backend/config/` is gitignored; copy `backend/config.example/application-local.yml` there to override
  `server.port`, `spring.datasource.url` or `skysens.auth.jwt-secret` (change `skysens.auth.public-origin` with the port).

### Local backend that follows development

`scripts/local-backend.sh` (Git Bash, `JAVA_HOME` = JDK 25) keeps a backend running that always matches
`origin/development`:

```bash
sh scripts/local-backend.sh          # foreground; Ctrl+C stops the backend it started
sh scripts/local-backend.sh stop     # from another terminal
sh scripts/local-backend.sh start-hidden       # start it now, hidden and detached (no console window)
sh scripts/local-backend.sh autostart-install  # start it hidden at every Windows login
sh scripts/local-backend.sh autostart-remove   # undo that
sh scripts/local-backend.sh status             # autostart installed? runner running? backend answering?
```

Autostart is a per-user `skysens-local-backend.vbs` launcher in your Startup folder (no admin, nothing system-wide);
the runner refuses to start twice, so installing again or starting by hand is safe. It needs no global `JAVA_HOME`:
the script uses `JAVA_HOME` if valid, else the path in `local-backend/java-home`, else the newest `~/.jdks/*25*`.
Install it from your main checkout (the launcher points at the script's location). `SKYSENS_LOCAL_DIR` and
`SKYSENS_LOCAL_PORT` set at install time are baked into the launcher.

- Everything lives in the gitignored `local-backend/` at the repo root: `worktree/` (its own detached worktree of
  `origin/development`; your checkout and branches are never touched, only `git fetch` runs), `config/` (put
  `application-local.yml` there, see `backend/config.example/`), `data/` (`jwt-secret`, persistent; the H2 database of
  older builds stays there as a backup, it is not migrated),
  `backend.jar`, and the logs `runner.log`, `backend.log`, `build.log`.
- Every 2 minutes it fetches; on a new commit it builds `:backend:bootJar` in its worktree and restarts the backend
  (Flyway migrates the kept database). If the build fails it logs why (`runner.log`, `build.log`), keeps the old
  backend running and waits for the next commit.
- The database is its own PostgreSQL container `skysens-local-postgres` on port 5433 (volume
  `skysens-local-postgres-data`), started through `scripts/dev-postgres.sh` before each backend start, so it never
  shares data with `bootRun`'s database. Docker must be installed; while Docker isn't running yet (e.g. right after
  login) the runner waits up to two minutes, else it logs it and retries at the next poll.
- Port 8080 by default. Environment variables: `SKYSENS_LOCAL_PORT`, `SKYSENS_LOCAL_POLL_SECONDS`,
  `SKYSENS_LOCAL_DIR`, `SKYSENS_LOCAL_REF`, `SKYSENS_LOCAL_DB_PORT` (5433). Don't run it together with `bootRun` on the
  same port.

Try the login endpoints (bash/Git Bash):

```bash
# Challenge (step 1 of the Mojang handshake)
curl -s -X POST localhost:8080/api/v1/auth/challenge -H 'Content-Type: application/json' -d '{"username":"Notch"}'
# Verify with an unknown id: 401 {"code":"challenge_invalid",...}. Verifying a real id twice gives the same on the
# second call (single use); the first call asks Mojang and answers 401 not_joined unless the client joined.
curl -s -X POST localhost:8080/api/v1/auth/verify -H 'Content-Type: application/json' -d '{"challengeId":"nope"}'
# Dev login (local profile only, loopback only): a token for the offline UUID of the name
curl -s -X POST localhost:8080/api/v1/auth/dev -H 'Content-Type: application/json' -d '{"username":"Player123"}'
# Any other /api/v1 path needs the token: 401 without it
curl -s -i localhost:8080/api/v1/events
```

Ingest and queries (bash/Git Bash, with the dev login token):

```bash
B=localhost:8080/api/v1
TOKEN=$(curl -s -X POST $B/auth/dev -H 'Content-Type: application/json' -d '{"username":"Player123"}' \
  | sed -E 's/.*"token":"([^"]+)".*/\1/')
AUTH="Authorization: Bearer $TOKEN"
NOW=$(($(date +%s)*1000)); S=7c9e6679-7425-40de-944b-e07fc1f90ae7; P=0f8fad5b-d9cb-469f-a165-70867728950e
BATCH="{\"schemaVersion\":1,\"events\":[
 {\"eventId\":\"a0000000-0000-0000-0000-000000000001\",\"type\":\"session.start\",\"kind\":\"MARK\",\"occurredAt\":$((NOW-3600000)),\"sessionId\":\"$S\",\"source\":\"skysens\"},
 {\"eventId\":\"a0000000-0000-0000-0000-000000000002\",\"type\":\"profit.gain\",\"kind\":\"DELTA\",\"occurredAt\":$((NOW-1800000)),\"profileId\":\"$P\",\"sessionId\":\"$S\",\"key\":\"Dungeons\",\"coins\":250000,\"source\":\"skysens\"},
 {\"eventId\":\"a0000000-0000-0000-0000-000000000003\",\"type\":\"time.active\",\"kind\":\"SPAN\",\"occurredAt\":$((NOW-60000)),\"durationMs\":3000000,\"profileId\":\"$P\",\"sessionId\":\"$S\",\"source\":\"skysens\"},
 {\"eventId\":\"a0000000-0000-0000-0000-000000000004\",\"type\":\"session.end\",\"kind\":\"MARK\",\"occurredAt\":$NOW,\"profileId\":\"$P\",\"sessionId\":\"$S\",\"source\":\"skysens\"},
 {\"eventId\":\"bad\",\"type\":\"drop.item\",\"kind\":\"DELTA\",\"occurredAt\":$NOW,\"sessionId\":\"$S\",\"source\":\"skysens\"}]}"
# First post: accepted 4, rejected [{eventId:"bad", index:4, reason:"invalid_event_id"}]. Second post: duplicates 4.
curl -s -X POST $B/events -H "$AUTH" -H 'Content-Type: application/json' -d "$BATCH"
curl -s -X POST $B/events -H "$AUTH" -H 'Content-Type: application/json' -d "$BATCH"
curl -s "$B/stats/totals?profile=$P" -H "$AUTH"         # rows per type, trackedMs 3600000
curl -s "$B/stats/coverage" -H "$AUTH"                  # one tracked interval of one hour
curl -s "$B/stats/breakdown?type=profit.gain&groupBy=key" -H "$AUTH"
curl -s "$B/stats/series?type=profit.gain&bucket=DAY&tz=Europe/Berlin" -H "$AUTH"   # local days, DST aware
curl -s "$B/profiles" -H "$AUTH"
curl -s "$B/events?limit=2" -H "$AUTH"                  # newest first, nextCursor for the next page
curl -s -X DELETE "$B/me/data" -H "$AUTH"               # {"deletedEvents":4}
```

A body over 1 MiB or more than 500 events gets 413 `payload_too_large`.

The real handshake (`/auth/verify` returning a token) needs a client with a Mojang session, i.e. the release jar in
a normal launcher; the dev client's offline account uses `/auth/dev`.

### Backend configuration

| Property | Env variable (prod) | Meaning |
|---|---|---|
| `skysens.auth.public-origin` | `SKYSENS_PUBLIC_ORIGIN` | The backend URL the mod is configured with, e.g. `https://bi.example.com`. Part of the Mojang `serverId`, so it must match the mod's `backendUrl` origin exactly (after normalisation, see `JoinHash`) |
| `skysens.auth.jwt-secret` | `SKYSENS_JWT_SECRET` | HS256 secret for the backend's tokens, at least 32 bytes, e.g. `openssl rand -base64 48`. Never commit it. Locally optional: without it a random one is generated per start (tokens then end with a restart) |
| `spring.datasource.url` / `username` / `password` | `SKYSENS_DB_URL` / `SKYSENS_DB_USERNAME` / `SKYSENS_DB_PASSWORD` | PostgreSQL, e.g. `jdbc:postgresql://localhost:5432/skysens` |
| `skysens.auth.require-https-origin` | (set in `prod`) | Startup fails unless the public origin is `https` |
| `skysens.auth.dev-login` | (never) | Enables `POST /api/v1/auth/dev`. Only `application-local.yml` sets it |
| `skysens.auth.rate-limit.per-ip` / `window` | | Requests per client IP and auth endpoint (IPv6 per /64), default 20 per minute. Deliberately no per-username limit (it would let anyone lock a player out), see [bi.md](architecture/bi.md#auth) |
| `skysens.coop.name-lookup` | | How co-op member names become UUIDs: `mojang` (default, Mojang's public profile API, no key) or `offline` (only the `local` profile, for dev-login players). `skysens.coop.mojang-api-url`, `lookup-timeout` (5 s) and `lookup-cache-ttl` (1 h) tune the Mojang lookup |
| `skysens.coop.share-rate-limit` / `share-rate-window` | | Share grants per player, default 30 per 10 minutes (each can cost Mojang lookups); stopping to share is never limited |
| `skysens.hypixel.api-key` | `SKYSENS_HYPIXEL_API_KEY` | Hypixel API key for collections and minions ([bi.md](architecture/bi.md#collections-and-minions)). Optional in every profile: empty = the feature answers `UNAVAILABLE`/`DISABLED`. Only sent as the `API-Key` header, never logged. Locally: put a key into the gitignored `backend/config/application-local.yml` or the environment; tests always use an empty one |
| `skysens.hypixel.rate-limit-requests` / `rate-limit-window` / `budget-share` | | The key's limit (default 300 per 5 minutes; Hypixel's `RateLimit-Limit` header wins) and the share this feature uses (0.8) |
| `skysens.hypixel.min-refresh` / `negative-refresh` | | How old a player's (or a co-op member's cached) data must be before Hypixel is asked again: 60 minutes, 10 minutes for negative results (no SkyBlock profile, Collections API off) |
| `skysens.hypixel.queue-size`, `player-requests` / `player-window`, `key-invalid-pause`, `error-retry`, `resources-ttl`, `retention`, `base-url`, `connect-timeout` / `read-timeout` | | Queue bound (200), endpoint calls per player (60 per 10 minutes), pause after a refused key (30 min), wait after a refused request (5 min), reuse of the collection/minion lists (1 h), deletion of unread data (30 days), Hypixel origin and timeouts (5 s / 20 s) |
| `skysens.networth.hypixel.ttl`, `fetch-limit` / `poll-limit` / `window`, `failure-hold`, `bazaar-ttl`, `threads` | | Networth (API) view ([networth.md](architecture/networth.md#networth-api-view-t085)): how long a computed profile is kept in memory (2 min), fetches a player may start (5) and endpoint calls (300) per 10 minutes, how long a failure is answered before the next fetch (10 s, longer when Hypixel gave a retry time), reuse of the public bazaar (5 min), fetches at the same time (2). Uses the `skysens.hypixel.*` key and budget |
| `skysens.prices.enabled` | | Whether the backend downloads the networth price feeds (default `true`; `false` in tests). The endpoints serve the stored copy either way |
| `skysens.prices.market-interval` / `catalog-interval` | | How often SkyHelper's market prices (5 minutes) and Hypixel's keyless items resource (1 hour) are downloaded ([networth.md](architecture/networth.md#price-feed-backend)) |
| `skysens.prices.market-url`, `items-url`, `retry`, `connect-timeout` / `read-timeout`, `max-body-bytes`, `min-market-entries`, `min-catalog-items` | | Sources, wait after a failed download (1 min), timeouts (5 s / 30 s), largest accepted answer (32 MiB), and the sizes below which a download counts as broken (5,000 prices, 2,000 items) |

Profiles: `local` (bootRun default: PostgreSQL from `scripts/dev-postgres.sh`, dev login, generated secret), `test`
(Testcontainers PostgreSQL, the tests) and `prod` (`-Dspring.profiles.active=prod` or `SPRING_PROFILES_ACTIVE=prod`;
PostgreSQL, every value above from the environment, startup fails if one is missing). Every profile is PostgreSQL;
Flyway creates the schema and Hibernate validates it at startup.

The client IP for rate limits and the dev-login loopback check is the TCP peer; no profile trusts forwarded headers.
Behind a reverse proxy every client would share the proxy's IP, so the production stack (and only it) sets
`SERVER_FORWARD_HEADERS_STRATEGY=native`; see [hosting.md](hosting.md#client-ip-behind-the-proxy) for when that is safe.

## Dev client (offline, singleplayer)

```bash
sh ./gradlew runClient
```

- Before testing settings or saved data, back up `run/config/skysens/` and restore it afterwards.
- Watch `run/logs/latest.log`. A broken change usually shows up as `Mixin apply failed`, `InvalidMixinException`,
  `ClassNotFoundException`/`NoClassDefFoundError` mentioning `de.vantrex`, or a new file in `run/crash-reports/`.
  The offline dev account always logs four harmless errors (user properties, Realms ×2, profile key pair).
- `/skysens` opens the config screen; Dev → Debug Mode turns on `ClientUtil.sendDebug` output in chat.
- `/mocklocation <map>` fakes a SkyBlock island, so location features can be checked offline. Most SkyBlock features
  still need Hypixel (`isOnSkyBlock()` comes from the Hypixel Mod API).
- After changing options, check that `run/config/skysens/config.json` holds them, that they survive a restart, and
  that no `config.json.broken-*` file appears.

### Fire Veil

- `/skysens fireveil test` plays a veil around you and one around a dummy with a wand that walks in a circle next to you,
  overlapping yours. It hands real particle packets to the packet listener. It only exists in singleplayer (not on
  servers, Realms or a world open to LAN) and works there whatever the *Where* option says. `/skysens fireveil test centre`
  lets the flames start at the caster instead of on the ring.
- The dummy is only drawn: clicks and pick block go through it, walking into it doesn't move you, and you can place a
  block where it stands. Nothing about it may reach the server.
- Check every *Replacement* in first and third person, *Hide Own Flames* and *Hide Other Players' Flames* one at a time
  (only that player's flames disappear), and a torch next to you (keeps its flames).
- `/skysens fireveil capture` (on Hypixel) writes every flame packet to `config/skysens/fireveil/capture-<time>.jsonl`:
  count, offsets, speed, the players within 10 blocks with their distance and held item, and which caster it was matched
  to. Run it again to stop; it stops by itself after 10 minutes. Compare it with `VeilRules`.

## BI (backend down and up)

Design: [architecture/bi.md](architecture/bi.md). The client must work the same whether the backend is running,
stopped, unreachable or failing. Back up `run/config/skysens/` first.

- `/bidev join` / `/bidev quit` fire the SkyBlock join/quit events (there is no Hypixel Mod API offline),
  `/bidev record [n]` records `dev.test` events, `/bidev status` prints the status line and the session cache.
  `/mocklocation hub` sets the island for `time.active`. `/bidev` exists only in the dev client.
- Queue files: `run/config/skysens/bi/queue/<uuid>/*.jsonl` (the dev account's UUID is its offline UUID).
- Backend running: `sh ./gradlew :backend:bootRun` (dev login is on in the `local` profile). Another port:
  `--args='--server.port=8085 --skysens.auth.public-origin=http://localhost:8085'` and the same URL as `biCategory.backendUrl` in `run/config/skysens/config.json` (the option is hidden in the config screen; the dev client defaults to `http://localhost:8080`).

Checklist:

- [ ] BI off (default): `/bidev join`, `/bidev record 5`: `/bidev status` counts them in the session cache, no `bi/queue`
  file is written, no BI line in the log, no network.
- [ ] BI on, backend stopped (refused) and unreachable (`http://10.255.255.1:8080`, a blackhole that tests the timeouts):
  no freeze, no chat message, one `BI: ...` warning in the log (then only at debug level, backoff 10 s up to 10 min),
  the status line says "Backend unreachable, retry in ...", events keep going to the queue.
- [ ] Quit the game with the blackhole URL: it closes as fast as without BI.
- [ ] Set Queue Size Limit low and record many events: the oldest files are dropped, one chat warning.
- [ ] Start the backend: within the backoff (or "Retry Now") the status turns "Logged in, up to date", the queue
  directory empties, the events are in the backend (`GET /api/v1/stats/totals` with the token, or `sh scripts/dev-postgres.sh psql`).
- [ ] Turn BI off and on while "on SkyBlock": `session.end` `BI_OFF` and a new `session.start` `BI_ON` with a new
  `sessionId` in the queue file; `/bidev quit` writes `session.end` `QUIT`; quitting the game while joined writes
  `SHUTDOWN`.
- [ ] Stop the backend while uploading: no error spam; after a restart the rest is uploaded, nothing twice.
- [ ] The real Mojang handshake is tested with the release jar in a real launcher (premium account): BI on,
  the default `https://backend.skysens.vantrex.de` (or `biCategory.backendUrl` in `config.json` pointing at a backend whose
  `public-origin` is the same URL). A saved `http://localhost:8080` becomes the production address on start (not in the dev client).

### Dashboard (`/skysens bi`)

Seed data: start the dev client with a fixed name (`sh ./gradlew runClient --args='--username BiDev'`), dev-login with
the same name (`POST /auth/dev {"username":"BiDev"}`) and `POST /events` sessions over several days with gaps (no
session on some days), `time.active`, `profit.gain`, `drop.*`, `bazaar.*`, `ah.*`, `coins.*`, extras, and a legacy import
(`source: "import"`, no `profileId`, `profit.gain` key `ALL_TIME` with `legacyScope=overall` plus per-activity
events, `drop.chest` key `LEGACY`).

- [ ] Every tab in 7 days: KPIs, charts and tables filled; days without a session are hatched "not tracked", not zero.
  Hovering a bar shows its values and the tracked share.
- [ ] Today (hours), 30 days (days), All time (weeks): the legacy import is not in any chart or ranged number; on All
  time the profit KPI says "incl. ... before BI" and "Profit by activity" has a "Before BI (imported)" row with the
  `overall` value (not overall plus the activities).
- [ ] Profile dropdown: each profile, "Unknown profile", "All profiles"; the import shows only in all/unknown.
- [ ] Session: "This session, local" note, numbers from the session cache, no charts; works with BI off.
- [ ] BI off: "BI is off" with "Open BI options" (opens the config on the BI category); no request in the backend log.
- [ ] Backend stopped: "Backend unreachable" within a second, the game never stutters, Retry works once it is back.
- [ ] Delete my data (sidebar link, BI options button, `/skysens bi delete` + `confirm`): 5 s disabled button, then
  "Deleted N events", the dashboard is empty, the queue directory is empty. Backend down: a readable error, nothing
  deleted. With BI off it still works (one login).

### Co-op sharing

The backend's `local` profile resolves names to offline UUIDs (`skysens.coop.name-lookup=offline`), so dev-login
players can share with each other. One player is the dev client (`--username BiDev`), the other is played with curl
(dev login as e.g. `BiMate`, `POST /events` with the same `profileId`, `PUT /api/v1/coop/<profileId>/share` with
`{"members":["BiDev"]}`). In the dev client, `/bidev coop <profileId> BiMate` stands in for the co-op widget.

- [ ] "Share with Co-op" asks for confirmation; turned on, the log says "sharing profile ... with 1 co-op member(s)" and
  `GET /coop/<profileId>` as BiMate lists BiDev in `sharedWithMe`; BiMate's `member=<BiDev uuid>` totals have BiDev's
  events of that profile and nothing of other profiles.
- [ ] Turned off: within a second the log says "stopped sharing", BiMate gets 403 for BiDev; BiDev's data is still there.
  Off while the backend is down, then restart the game and the backend: the withdrawal is sent after login.
- [ ] Dashboard on that profile: the member selector shows "Only me", "Co-op total", "BiMate"; every tab follows it;
  "All profiles" has no selector. Co-op tab: "Members sharing", "You share", co-op profit and a row per member.
- [ ] On Hypixel (user): with a real co-op, both members turn sharing on and see each other in the Co-op tab.

## On Hypixel

Hypixel-only behaviour (chat commands, bazaar, dungeons, prices) is tested by the user in their own launcher instance.
Don't send automated input on Hypixel; ask the user to perform in-game actions, and only read the screen and logs.
Party chat commands are tested in a party with only the user in it. Test once without and once with SkyHanni and
Odin installed, because the integrations change which code path answers.

## Macros

Developer guide: [architecture/macros.md](architecture/macros.md). Run this list after touching `features/macro/`, the
raw input mixins, the party/pet/dungeon/slayer/sidebar/mayor/transfer trackers or the macro config. Back up
`run/config/skysens/` first (it contains `repositories/MacroRepository.json`).

### Offline (dev client)

Setup: `runClient`, then Dev -> **Macros Outside SkyBlock** on. `/mocklocation hub` (or `private_island`, `catacombs`, `null`)
fakes the island. Items: `/give @s diamond_sword[custom_data={id:"HYPERION",modifier:"heroic",enchantments:{ultimate_wise:5}}]`
and a pet item
`/give @s player_head[custom_data={id:"PET",petInfo:'{"type":"GOLDEN_DRAGON","tier":"LEGENDARY","exp":0}'}]`.

- [ ] Startup: no crash before the title screen (GLFW during init), no `Mixin apply failed` for `KeyboardHandlerMixin`/`MouseMixin`; `/skysens macros debug` prints the counts.
- [ ] **Basic:** `/skysens macros` -> **+** macro, bind a key (also a mouse side button and Ctrl+key), add a *Show toast* action, wire it, close. Press the key in the world: the toast shows, the key does nothing else.
- [ ] **Passthrough:** bind `Q` to an action behind *Island is Hub*. In the Hub `Q` fires and does not drop the item; after `/mocklocation private_island` `Q` drops the item as usual. Same for a path with no action.
- [ ] **Press modes:** one key with single press, double tap and long hold macros: single fires after the window, double tap on two quick presses (second press swallowed), long hold after about half a second.
- [ ] **Gate:** nothing fires with any screen open: chest, bazaar, player inventory, chat, the macro editor, the pause menu.
- [ ] **Sneak/sprint:** a macro on a plain letter still fires while holding Shift (sneak) or Ctrl (sprint).
- [ ] **Logic:** If true/false; Switch picks the first matching rule; with two matching rules the *Several Matches Warning* appears (chat, toast, off).
- [ ] **Two macros on one key** show a badge on both triggers; switching one off removes it; the upper macro in the list wins.
- [ ] **Unknown state:** offline the party is never known. `If not in party -> toast` does **not** fire, the key passes through, the red hint "Macro skipped: party state not known yet" appears at most every 3 s, the Executions tab shows a grey "?" with the reason and `/skysens macros log` prints it. Switch *Else* is skipped too.
- [ ] **Conditions:** island/zone with `/mocklocation`; held item id, wildcard `*_SWORD`, reforge, enchantment; **Use held item** with the Hyperion and with an empty hand (disabled, tooltip); active pet condition with the pet item is *not* matched by held-item rules; sneaking; SkyBlock time and calendar event; placeholders `{{ island }}`, `{{ heldItem.id }}` in a toast; an unknown `{{ foo }}` shows a warning badge.
- [ ] **Cooldown / rate limit:** *Cooldown (ms)* blocks a second press (hint "on cooldown"); two *Send chat* macros on different keys pressed quickly: the second is dropped with the rate-limit hint. The same chord bound in two macros sends only one command per press.
- [ ] **Editor:** drag-select, pan (middle-drag, Space+drag, wheel), zoom, fit; picker via Tab and by dropping a wire on empty canvas; disable node (D); sticky note; Ctrl+Z/Y over a move, an edit, a delete, a macro delete and rename; Ctrl+C/V between two macros; Ctrl+S "Saved"; F1 list; the first-run tour (delete `macroTutorialSeen` to see it again).
- [ ] **Import/export/templates:** Export a macro, Import it back (arrives switched off, unique name); import garbage and a newer-version document (toast with a readable message, nothing added); all five templates insert switched off.
- [ ] **Persistence:** restart: macros, order, active state and zoom/pan are back. Add `{"id":"x","type":"future.node","x":0,"y":0,"params":{"a":1},"zzz":true}` to a workflow in `MacroRepository.json`, open the editor (shows an "Unknown" node with an error badge), save, check the node and its extra key are still in the file.
- [ ] **Broken file:** replace `MacroRepository.json` with `{ not json`. The client starts, the macro list is empty, `MacroRepository.json.broken-<ms>` exists. Restore your backup afterwards.
- [ ] **Key conflicts:** a trigger on `Q` (Drop Item) shows a warning badge and one chat line after saving; F3-based debug mappings are ignored.
- [ ] **Layouts:** on a non-QWERTY layout Ctrl+Z in the editor is the key printed Z.
- [ ] `config.json` holds the Macros and General options, survives a restart, no `config.json.broken-*`.

### On Hypixel (ask the user)

Do not send automated input; ask for the actions and read the log and screen.

- [ ] **Rejoin / unknown state:** be in a party, `/lobby`, rejoin SkyBlock and immediately press a key bound to `If not in party -> toast`. Nothing fires, the log says "party state not known yet". After a few seconds it fires only if really not in a party.
- [ ] Party: in party / is leader / size / member present, with and without being leader; `{{ party.leader }}`.
- [ ] Dungeon: floor condition F7 vs M7, own class (Mage), a party member's class (Healer), `dungeon.*` placeholders; activity *In a dungeon*.
- [ ] Slayer: quest active / boss spawned / none, boss name and tier; after a rejoin the state comes back from the sidebar.
- [ ] Pet: active pet after `/pets` summon, autopet and a loadout switch; after a rejoin the saved pet counts as known; `{{ pet.type }}`.
- [ ] Mayor / perk (e.g. Diana's *Mythological Ritual*), SkyBlock time window, a sidebar event (mining event, Jacob's contest, Kuudra tier) and Diana activity.
- [ ] **Transfer cooldown:** option on, press a `/warp`/`/hub` macro right after a server switch: red "Waiting for transfer cooldown" hint, the command goes out when the cooldown ends. Press two different macros while waiting with *Keep newest* (only the last is sent) and *Queue all* (both, in order, about 1.2 s or one transfer apart, never back to back; a fourth press fails with a hint). Spam a `/warp` macro during the cooldown: after 3 presses in 2 s the rest get the rate-limit hint. Two queued `/warp`s: the second waits until the first one's transfer cooldown is over instead of being refused. With the option off the command is refused by Hypixel. A refused macro command is never resent (hint "was refused, press again"). A non-transfer command (e.g. `/pc hi`) is never delayed.
- [ ] **Press modes exclude each other:** a key with single, double tap and long hold toasts: a double tap shows only the double tap toast, a long hold only the long hold toast, a short press only the single one. With the double tap behind a false condition, a double tap shows nothing (no single). Hold a long-hold key and alt-tab before 450 ms: the long hold does not fire.
- [ ] **Learned transfer commands:** `/skysens macros transfer` lists defaults and learned roots; `forget` removes them. `/pc` is never learned.
- [ ] One action per key press: no key ever produces two commands; mouse side buttons work; rate limit holds.
- [ ] Repeat once without and once with SkyHanni and Odin installed; their key bindings may interact with passthrough.
