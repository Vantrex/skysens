# Backend code structure

How the Spring Boot backend (`backend/`, package `de.vantrex.skysens.backend`) is organised. What it does (API,
auth, event model, co-op sharing) is in [bi.md](bi.md); how it is hosted in [../hosting.md](../hosting.md); how to
run and test it in [../testing.md](../testing.md#backend).

## Packages: one hexagon per feature

The code is organised by feature, and each feature is a small hexagon (ports and adapters). Endpoint paths below are
relative to `/api/v1` (constants in `shared`'s `ApiPaths`), except `/api/status`.

```
de.vantrex.skysens.backend
├── SkysensBackendApplication
├── common/                     shared by every feature, knows none of them
│   ├── config/                 ClockConfig (the Clock bean)
│   ├── error/                  ApiException: framework-free, becomes the { code, message } error body
│   ├── ratelimit/              RateLimiter, ClientAddresses (IPv6 per /64)
│   ├── validation/             Params: request values parsed into 400 invalid_request
│   └── web/                    ApiExceptionHandler
└── <feature>/                  auth, player, event, query, coop, premium, progress, prices, networth, patchradar, push, status
    ├── domain/                 plain Java: the feature's types and rules
    ├── application/
    │   ├── port/in/            use cases: what other code may ask of the feature
    │   ├── port/out/           what the feature needs from outside (database, Mojang, tokens)
    │   └── service/            implements port.in using port.out
    └── adapter/
        ├── in/web/             REST controllers (and the auth filter); call port.in only
        └── out/<technology>/   persistence (JPA + native SQL), mojang, jwt, memory, ...: implement port.out
```

| Feature | What it owns |
|---|---|
| `auth` | Mojang login handshake (challenge, verify), dev login, JWT issue/verify, the bearer token filter |
| `player` | `player` and `profile` tables, `GET /profiles`, `DELETE /me/data` (deletes across features through their use cases) |
| `event` | `POST /events` (validation, clock skew, idempotent insert; hands inserted `networth.*` events to networth's projection), deleting events, pruning by age (`PruneEventsUseCase`, networth's item events only) |
| `query` | `GET /stats/*`, `GET /events`, `SnapshotReadingsQuery` (newest SNAPSHOT readings of a scope, for networth): scopes, member resolution (`ResolveScopeUseCase`, the only access decision of the read endpoints: its 403 comes before other parameters' 400 as it always did), aggregates, coverage, paging |
| `coop` | `coop_share` grants, Mojang name lookup, `GET /coop/{profileId}`, `PUT /coop/{profileId}/share` |
| `premium` | `premium_player` (read only), `shared_player_scale`, `GET /me`, `PUT/DELETE /me/player-scale`, `GET /public/player-scales` |
| `progress` | `skyblock_progress`, `skyblock_profile_cache`, `hypixel_resource_cache`, `GET /me/skyblock/progress`: collections and crafted minions from the Hypixel API (backend key, request budget, queue, worker), see [bi.md](bi.md#collections-and-minions). Owns the key's budget (`HypixelGate`) for every feature: `FetchHypixelDataUseCase` makes keyed requests for others on it |
| `prices` | `price_feed`, `GET /prices/market`, `GET /prices/catalog`: SkyHelper's market prices (every 5 minutes) and Hypixel's keyless items resource (hourly, reduced to the networth catalog), downloaded by a scheduler and served to logged-in players, see [networth.md](networth.md#price-feed-backend) |
| `networth` | `networth_item`, `networth_sync`: the item set projected on ingest, `GET /networth/latest`, `/series`, `/items`, the daily 90-day prune of item events, see [networth.md](networth.md#backend-t079); `GET /networth/hypixel`: the Networth (API) view, computed from the Hypixel profile API and kept in memory only, see [networth.md](networth.md#networth-api-view-t085) |
| `patchradar` | `patch_note`, public `GET /public/patch-notes`: polls the SkyBlock alpha and patch notes RSS feeds (conditional GET), reads new Hypixel Team threads, matches item names against the prices catalog, order suggestions from the keyless bazaar, see [patch-radar.md](patch-radar.md) |
| `push` | WebSocket `/api/v1/push` (bearer token on the handshake): `BroadcastUseCase` sends a JSON message to every connected mod, see [patch-radar.md#push](patch-radar.md#push) |
| `status` | `GET /api/status` (including `hypixelApi` from progress's `HypixelStatusQuery`) |

The REST API types (request and response DTOs, error codes, paths, validators) live in the `shared` module
(`de.vantrex.skysens.shared.bi.*`) because the mod uses them too. They are plain Java, so application services may use
them as their use cases' parameters and results.

## Dependency rules

Dependencies point inwards: `adapter` → `application` → `domain`. `ArchitectureTest` (ArchUnit, runs in
`sh ./gradlew build`) enforces:

- `domain` depends only on `java.*`, `shared`, `common.error`/`common.validation` and other features' `domain`.
- `application` uses no adapter technology: no Spring Web/HTTP, servlet, JDBC, JPA, Spring Data, Hibernate, Jackson or
  Nimbus, and no `adapter` package. Spring's stereotypes, `@Transactional`/`TransactionTemplate`, scheduling and
  `@ConfigurationProperties` are allowed.
- `port` never depends on `service`.
- `adapter.in` calls `application.port.in` only: never a service, a `port.out` or an `adapter.out`.
- `adapter.out` never uses `adapter.in` or `port.in`.
- `common` depends on no feature; `common.error`, `common.validation` and `common.ratelimit` are plain Java.
- A feature uses another feature only through that feature's `application.port.in` or `domain`. For example
  `ProfileService` asks coop's `CoopGrantQuery`, `IngestService` calls player's `RecordPlayerUseCase`, and
  `CoopService` gets member names through player's `PlayerNamesQuery` instead of a SQL join.

Where new code goes: a new endpoint is a controller method in `adapter/in/web` calling a (new) use case in
`port/in`, implemented by a service; new database access is a method on a `port/out` interface, implemented in
`adapter/out/persistence`. If a rule fails, the dependency is in the wrong layer; don't loosen the test.

## Persistence

PostgreSQL in every profile (production, local development, tests). **Flyway owns the schema**
(`backend/src/main/resources/db/migration/`, `V1`..`V8`; never edit an applied migration, add a new one).
Hibernate only checks at startup that the entities match it (`spring.jpa.hibernate.ddl-auto: validate`), and
`spring.jpa.open-in-view` is off.

Each table has a JPA entity in its feature's `adapter/out/persistence`, package-private, next to a Spring Data
repository and the adapter that implements the feature's `port.out`. Entities never leave the adapter; it maps them
to domain records. Table and column names are persisted names: changing them needs a migration and breaks nothing
only if the entity changes with it.

JPA (JPQL) is the default. Native SQL (through `JdbcClient`, in the same transaction) is used only where JPA can't
express the statement:

| Where | Why native |
|---|---|
| `EventPersistenceAdapter.insertIfAbsent` | `INSERT ... ON CONFLICT (player_uuid, event_id) DO NOTHING`: the idempotent ingest, its update count is the duplicate count ([bi.md](bi.md#idempotent-ingest)). JPA has no insert-if-absent; `persist` of an existing key fails and aborts the transaction on PostgreSQL |
| `PlayerPersistenceAdapter.upsert`, `ProfilePersistenceAdapter.touch`, `PlayerScalePersistenceAdapter.put`, `ProgressPersistenceAdapter.save`, `CatalogPersistenceAdapter.save`, `PriceFeedPersistenceAdapter.save` | Atomic `INSERT ... ON CONFLICT DO UPDATE`, safe against concurrent requests. A JPA `save` with an assigned id reads then writes (a race) and would overwrite `first_seen`; `touch` widens first/last seen and keeps the newer profile name in one statement |
| `StatsPersistenceAdapter.seriesSlices`, `newestReadings`, `latest` | Time buckets (`EXTRACT(EPOCH ...)` into 15-minute slices) and window functions (`ROW_NUMBER() OVER ...`) |
| `CoveragePersistenceAdapter` | Sessions with `HAVING` over aggregates joined back to their events |
| `ProgressPersistenceAdapter.delete` | `data -> 'profile' -> 'members' @> '[{"uuid": ...}]'`: JSONB containment finds the cached profiles that list the player as a member |
| `SnapshotReadingPersistenceAdapter.newest`, `.newestPerSlice` | Window functions (`ROW_NUMBER() OVER ...`): the newest SNAPSHOT per member, type and key (and 15-minute slice), for networth |
| `EventPersistenceAdapter.deleteOlderThan` | `DELETE ... WHERE (player_uuid, event_id) IN (SELECT ... LIMIT :n)`: JPQL has no limit in a delete; chunks keep the daily prune from holding one long lock |
| `NetworthItemPersistenceAdapter.upsert`, `.remove`, `.retainReading`, `NetworthSyncPersistenceAdapter.find`, `.save` | The projection on ingest: atomic upserts, and all of it native because it runs under a JDBC savepoint, where managed JPA entities would neither see the native writes nor be rolled back with the savepoint |
| `JdbcDatabaseProbe` | `SELECT 1` for `/api/status` |

Everything else is JPQL: lookups, the profile list, co-op grants, premium checks, deletes (bulk `DELETE` queries),
and the query feature's totals, breakdown and event pages. The query feature reads the `event` table through its own
read-only entity `EventView` (`@Immutable`); the event feature, which owns the table, has `EventEntity`.

`ScopeSql` is the one place that turns an `EventScope` (owners, profile, time range, types, attribute) into a
condition, as native SQL or as JPQL on `EventView`. The owner filter `player_uuid IN (:owners)` is the only access
control of the read endpoints, so no query may build its own.

Savepoints: the networth projection runs inside the ingest's transaction, and on PostgreSQL one failing statement
aborts the whole transaction. Its work runs under a JDBC savepoint (`networth`'s `Savepoints` port, `JdbcSavepoints`)
on the transaction's connection; Spring's `PROPAGATION_NESTED` can't be used, because the `JpaTransactionManager` only
nests through the JPA dialect and Hibernate's has no savepoints.

Transactions: use cases that write more than one table are `@Transactional` (`IngestService`, `PlayerDataService`,
the share in `CoopService` via `TransactionTemplate`); the read services are `@Transactional(readOnly = true)`. The
bulk `DELETE` queries of the Spring Data repositories are `@Transactional` themselves, so they also work from a
service without a transaction (`PlayerScaleService`).

## Hypixel API caching (`progress`)

Every Hypixel request costs budget of one shared key (300 per 5 minutes), so `SkyblockProgressService` caches
strictly. Each rule has a test in `SkyblockProgressServiceTest` (no Spring) and, where the database is involved, in
`SkyblockProgressApiTest`.

| Rule | How |
|---|---|
| 1. A player's fetch is reused for `min-refresh` (60 min) | One row per player in `skyblock_progress`. While it is younger, the answer comes from it and nothing is queued, whatever the request asks: an unknown `profile` is 404 until the next refresh, so a client can't force a fetch |
| 2. Co-op members reuse each other's fetch | Every fetch also writes each of its profiles to `skyblock_profile_cache` (one row per profile id, never replaced by an older fetch). A member asking for that profile id within `min-refresh` is answered from it, if the cached copy lists them as a current member. A queued fetch whose asked-for profiles were cached by another member meanwhile is dropped before it costs a request. Without a profile id the player needs their own fetch (only it tells which profile is selected) |
| 3. Single flight | A player is queued or being fetched at most once (concurrent requests share it). A member asking for a profile that a queued or running fetch is expected to return (that player's known profiles and the one they asked for) waits for it instead of queueing their own |
| 4. Negative results are cached shorter | A fetch with no SkyBlock profile, or with the player's Collections API off on their selected profile, is reused for `negative-refresh` (10 min) instead of 60. Decided by the stored data, never by the request. A request Hypixel refused (400, 422) blocks that player for `error-retry` (5 min, in memory) |
| 5. The keyless lists at most once per `resources-ttl` (1 h, configurable) | Kept in memory and in `hypixel_resource_cache` (row `catalogs`); after a restart (every deploy) the worker reads them from there and only asks Hypixel when they are older than `resources-ttl`. They cost no key budget; the hour keeps new collections and tiers current. A failed load is retried after a minute |

Other features ask Hypixel only through progress's `FetchHypixelDataUseCase` (networth's API view): synchronous, one
request each from the same gate (nothing queued, cached or stored by progress), and the answer moves the gate like the
worker's (headers, 429, 403, errors). `SkyblockProgressServiceTest` checks that both share the budget and the pauses.

`skyblock_profile_cache` rows are deleted after `min-refresh` (nobody may reuse them later) by the hourly cleanup,
and with `DELETE /me/data` of any member they list. Players' rows go after 30 days unread.

## Tests

`sh ./gradlew build` runs them. Database tests run against PostgreSQL 17 (the production version) in a Docker
container that Testcontainers starts once per test JVM: `application-test.yml` uses the `jdbc:tc:postgresql:17:`
URL, and every `@SpringBootTest` shares that container (tests use fresh UUIDs, so they don't see each other's data).

Without Docker, `DockerAvailableCondition` skips the database tests (every `@SpringBootTest` and `@RequiresDocker`
class) with "Docker is not available" in the report, and the other tests still run. In CI (`CI` environment variable
set, as on GitHub Actions) they are never skipped: there a missing Docker fails the build.

- API tests (`*ApiTest`, `AuthFlowTest`, `DevLoginTest`) go through MockMvc and the real database; Mojang's session
  server is a `@MockitoBean`.
- Persistence adapter tests (`PlayerPersistenceAdapterTest`, `EventPersistenceAdapterTest`) check the native SQL;
  `JdbcSavepointsTest` checks that a failed statement under a savepoint leaves the JPA transaction usable.
- `NetworthApiTest` covers the networth projection (full list, changes, duplicates, gaps, malformed events), the three
  endpoints with co-op access, deletion and the 90-day prune; the rules themselves are unit tested without a database
  (`NetworthProjectionServiceTest` with in-memory stores, `NetworthLedgerTest`, `SyncStateTest`, `ItemChangeTest`).
- `SkysensBackendApplicationTests` starts the context, so Flyway runs every migration and Hibernate validates the
  entities against them.
- `ArchitectureTest` checks the dependency rules above; plain unit tests cover the domain (`CoverageCalculatorTest`,
  `HypixelGateTest`, `ProgressCalculatorTest`), services with fakes (`SkyblockProgressServiceTest`) and adapters with a
  fake HTTP server (`MojangSessionClientTest`, `MojangNameLookupTest`, `HypixelHttpClientTest` with the fixtures in
  `src/test/resources/hypixel/`, see their README: the profiles fixture is constructed, not captured).
- `SkyblockProgressApiTest` replaces the Hypixel port with a mock (`@MockitoBean HypixelApi`): no test ever calls
  Hypixel, and `application-test.yml` sets an empty key.
- The price feed never downloads in tests (`skysens.prices.enabled: false` in `application-test.yml`).
  `PriceFeedServiceTest` checks the refresh rules with fakes, `PriceFeedHttpClientsTest` both downloads against a fake
  HTTP server (fixture `src/test/resources/prices/items.json`, see its README), and `PriceFeedApiTest` mocks the two
  sources (`@MockitoBean SkyHelperPrices`, `HypixelItemsResource`).
