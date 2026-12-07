# Architecture overview

## Gradle modules

The repository is one Gradle build with three modules (`settings.gradle.kts`). The root has no build script; each
module declares its own plugins. `gradle.properties` (versions, `mod_version`) stays at the root and applies to all.

| Module | Directory | What it is |
|---|---|---|
| `:mod` | `mod/` | The Fabric client mod (Loom). Builds the release jar `mod/build/libs/skysens-<version>.jar` |
| `:shared` | `shared/` | Plain Java 25 library (`de.vantrex.skysens.shared`) for DTOs and helpers used by both the mod and the backend, and the networth valuation engine (`shared/.../networth`, see [networth.md](networth.md#valuation-engine-sharednetworth-t077)). No Minecraft, Fabric or Spring dependencies. Shaded (not relocated) into the mod jar |
| `:backend` | `backend/` | Spring Boot server (`de.vantrex.skysens.backend`). Built and tested in CI, never published |

Dependencies: `mod` → `shared` ← `backend`. The mod and the backend never depend on each other.

`sh ./gradlew build` builds all three. `sh ./gradlew runClient` starts the mod's dev client with the game directory
`run/` at the repository root (set via `runDir("../run")` in `mod/build.gradle.kts`).
`sh ./gradlew :backend:bootRun` starts the backend on port 8080 with the `local` profile, which uses PostgreSQL in
Docker from `scripts/dev-postgres.sh` (localhost:5432). The backend's tests run against a Testcontainers PostgreSQL,
the `prod` profile against PostgreSQL from environment variables. Flyway owns the schema
(`backend/src/main/resources/db/migration/`); data access is Spring Data JPA plus native SQL where needed. The
backend's code is one hexagon (domain, application ports and services, adapters) per feature, checked by an ArchUnit
test: see [backend.md](backend.md). `GET /api/status` and `/actuator/health` show that it is up. Backend
configuration (JWT secret, public origin, dev login) is in [testing.md](../testing.md#backend-configuration); the
BI API and auth design in [bi.md](bi.md).

## Source sets

Loom splits the mod's code into two source sets (`splitEnvironmentSourceSets()` in `mod/build.gradle.kts`):

- `mod/src/main/` holds only resources and an empty `Skysens` main initializer: `fabric.mod.json`,
  `skysens.client.mixins.json` and `skysens.accesswidener`.
- `mod/src/client/` holds the actual mod: `de.vantrex.skysens.client.*`, plus `assets/skysens/` (lang file and the
  config screen fonts).

## Startup

`SkysensClient.onInitializeClient()` runs once, in this order:

1. Creates `config/skysens/`.
2. `RepositoryRegistry.loadRepositories()` reads the JSON repositories (see
   [config-and-persistence.md](config-and-persistence.md)).
3. `SkysensConfig.getConfig()` loads `config/skysens/config.json` through MoulConfig.
4. `MacroService.init()` parses the already loaded `MacroRepository` into workflows, builds the trigger index and registers
   the macro client tick; `TransferWaitQueue.init()` registers its event listeners. **Nothing on this path may call GLFW**
   (key names, windows), see [platform.md](platform.md#nothing-may-call-glfw-during-mod-init).
5. Subscribes to the Hypixel Mod API location packet. That packet is the only source of `isOnSkyBlock()` and
   fires `SkyblockJoinEvent` / `SkyblockQuitEvent`. It also feeds `LocationService` (location, then zones).
6. Adds shutdown hooks that save the config and the repositories.
7. Registers the `/skysens` client command tree (config screen, `scale export|import|reset`,
   `dungeon profit [reset [alltime]]`, `macros [reload|debug|log]`) and the dev-only `/mocklocation`.
8. Registers the Fabric hooks in `platform/hook/` (use, tick, chat, keys). Their static init touches
   `FeatureService.getInstance()`, which creates and registers every feature.
9. Starts `ProfitService`.
10. `BiRecorder.init()` starts BI (see [bi.md](bi.md#mod-side)): the session tracker, the queue thread and the uploader
    thread. With BI off they only keep the session cache; nothing is written for upload and nothing is sent.

`SkysensClient.SCHEDULER` is a small daemon-thread pool for delayed work. Anything that touches Minecraft state
must hop back with `Minecraft.getInstance().execute(...)`.

## Layers and dependency direction

```
platform (mixin, hook) ──► core (Feature interfaces, FeatureRegistry, events)
                                   ▲
features/<name> ───────────────────┘
      │
      ├──► skyblock (location, player, price, profit, domain events)
      ├──► integration (SkyHanni, Odin, Hypixel API; reflection only)
      ├──► chatcommand, notification, stats, persistence
      └──► config (SkysensConfig root)
ui ──► config (reads MoulConfig's processed option tree)
```

- `platform` should talk to features through the hook interfaces in `core/feature/`. There are a few direct calls
  where a hook interface would only have one implementation: the visuals render helpers (`EntityScaleHelper`,
  `SkysensRenderStateExt`, and `WorldViewSnapshot` for the config screen's held item preview), `DungeonRunDetector` (from `ChatComponentMixin`), `InternalStatsProvider` (from
  `ServerStatsMixin`) and `WarpToMenuScreen` (from `ChatHandler`/`KeyHandlers`). Don't add more without a reason.
- A feature may use any shared package, but not another feature's internals. If two features need the same
  thing, move it to `skyblock/` (domain logic) or `util/` (generic helpers).
- `SkysensConfig` is the root that references every category, so `config/` imports each feature's `config/`
  subpackage. That cycle is intended: the config tree has to know all categories.

## Where new code goes

| You are adding… | Put it in… |
|---|---|
| A new user-facing feature | `features/<name>/`, its options in `features/<name>/config/` |
| A behaviour change that needs a new injection point | A mixin in `platform/mixin/` plus a hook interface in `core/feature/` (see [platform.md](platform.md)) |
| Reusable SkyBlock knowledge (zones, item ids, prices, player state) | `skyblock/<area>/` |
| A `!command` | Generic: `chatcommand/impl/`. Owned by one feature: that feature's package |
| Data that must survive restarts | A repository registered in `RepositoryRegistry` |
| Reading another mod's data | `integration/<mod>/`, behind a provider or bridge interface with a fallback |

## Singletons

Services are eager singletons (`@Getter private static final X instance = new X()`), reached through
`X.getInstance()`. Config is read live through `SkysensConfig.getInstance().<category>.<field>`. Features read it
on every call (usually in `isActive()`), so toggling an option takes effect immediately.
