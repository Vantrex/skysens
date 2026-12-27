# SkySens

Fabric client mod for Hypixel SkyBlock (Minecraft 26.2, Java 25, Gradle Kotlin DSL).

## Build and run

- There is no `gradlew.bat`; run `sh ./gradlew build` (Git Bash). `JAVA_HOME` must point to a JDK 25
  (e.g. a Corretto 25 under `~/.jdks/`); it isn't set globally.
- The build has three modules: `mod/` (the Fabric mod), `shared/` (plain Java library shaded into the mod, also used by
  the backend; no Minecraft deps) and `backend/` (Spring Boot, not published). `sh ./gradlew build` builds all of them.
- `sh ./gradlew runClient` starts a dev client using `run/` at the repo root (config in `run/config/skysens/`, log in
  `run/logs/latest.log`).
- `sh ./gradlew :backend:bootRun` starts the backend on port 8080 (profile `local`), against PostgreSQL in Docker:
  start it first with `sh scripts/dev-postgres.sh` (localhost:5432, data in a Docker volume). The backend's DB tests
  use Testcontainers (Docker); without Docker they are skipped locally and always run in CI. Backend code structure
  (hexagonal per feature, JPA): [docs/architecture/backend.md](docs/architecture/backend.md).
  Logins survive restarts (the generated JWT secret is kept in `backend/data/jwt-secret`); overrides go in the
  gitignored `backend/config/application-local.yml`. `scripts/local-backend.sh` runs a backend that follows
  `origin/development`, see [docs/testing.md](docs/testing.md#local-backend-that-follows-development).
- The release jar is `mod/build/libs/skysens-<version>.jar` (not `-dev`). MoulConfig is shaded and relocated into it.
- The mod has no unit tests. Verify changes in the dev client, see [docs/testing.md](docs/testing.md).

## Architecture in one screen

Almost all mod code lives in `mod/src/client/java/de/vantrex/skysens/client/`, organised **by feature**:

| Package | What lives there |
|---|---|
| `SkysensClient` | Entry point: loads repositories and config, wires Hypixel Mod API, hooks, `/skysens` commands |
| `core/` | Framework: `Feature` + hook interfaces, `FeatureRegistry`/`FeatureService`, the `SkysensEvent` bus |
| `platform/` | Minecraft-facing glue only: `mixin/` (all mixins) and `hook/` (Fabric API callbacks). Dispatches into features |
| `features/<name>/` | One package per feature, with its own `config/` subpackage for its config classes |
| `chatcommand/` | `!command` framework for party/co-op chat, commands in `impl/` (feature-owned commands live in their feature) |
| `skyblock/` | Shared SkyBlock domain: location/zones, player state, item prices, profit, domain events |
| `integration/` | Optional adapters to SkyHanni, Odin and the Hypixel price API, via reflection |
| `config/` | `SkysensConfig` root (MoulConfig) plus the categories that don't belong to one feature |
| `ui/` | The custom config screen built on top of MoulConfig's option tree |
| `persistence/` | `RepositoryRegistry`: JSON repositories in `config/skysens/repositories/` |
| `notification/`, `stats/`, `util/` | Notification display, server TPS/ping, small helpers |
| `backend/` | Shared backend access: HTTP client, the general login (Mojang handshake), a worker thread |
| `update/` | Opt-in dev build auto-updater (GitHub `dev-latest`), jar swap via a helper process after exit |

Dependencies point inwards: `platform` → `core` ← `features` → `skyblock`/`integration`/`config`. Features never
reference mixins; mixins mostly loop over the feature lists in `FeatureRegistry` (a few call one feature directly).

## Read before working on…

| Topic | Doc |
|---|---|
| Gradle modules, startup order, layers, where new code goes | [docs/architecture/overview.md](docs/architecture/overview.md) |
| Adding or changing a feature, the hook interfaces, events | [docs/architecture/features.md](docs/architecture/features.md) |
| Mixins, Fabric hooks, access widener | [docs/architecture/platform.md](docs/architecture/platform.md) |
| Config options, the config screen, saved data | [docs/architecture/config-and-persistence.md](docs/architecture/config-and-persistence.md) |
| `!commands` in party/co-op chat | [docs/architecture/chat-commands.md](docs/architecture/chat-commands.md) |
| Conditional macros (nodes, conditions, engine, editor) | [docs/architecture/macros.md](docs/architecture/macros.md) |
| BI / tracker system (event model, backend, auth, upload queue, co-op sharing) | [docs/architecture/bi.md](docs/architecture/bi.md) |
| Networth (event types, categories, item list sync, price feed, 90-day item retention) | [docs/architecture/networth.md](docs/architecture/networth.md) |
| Backend code: hexagonal packages, dependency rules (ArchUnit), JPA vs native SQL, backend tests | [docs/architecture/backend.md](docs/architecture/backend.md) |
| Backend login used by all features, premium players, shared player scale | [docs/architecture/shared-player-scale.md](docs/architecture/shared-player-scale.md), [bi.md#auth](docs/architecture/bi.md#auth) |
| Production backend: server layout, deploy, database access, backups | [docs/hosting.md](docs/hosting.md) |
| Patch radar: alpha/patch notes feeds, item matching, alert, dashboard tab | [docs/architecture/patch-radar.md](docs/architecture/patch-radar.md) |
| Location/zones, prices, profit, SkyHanni/Odin integration | [docs/architecture/skyblock-and-integrations.md](docs/architecture/skyblock-and-integrations.md) |

## Rules that are easy to break

- **Don't rename persisted names.** Repository class names are their file names (`ProfitRepository.json`), and
  config field names are JSON keys. Renaming either silently resets users' data. Moving a class to another package is fine.
  Moving an option needs a `ConfigMigration` class (one per migration, in `config/migration/`), see
  [config-and-persistence.md](docs/architecture/config-and-persistence.md).
- **Register new things explicitly.** Features in `FeatureService.register()`, chat commands in `ChatCommandService`,
  repositories in `RepositoryRegistry`, config migrations in `ConfigMigrations`, mixins in `mod/src/main/resources/skysens.client.mixins.json`. Nothing is
  discovered by classpath scanning; `@SkySensFeature` is only a marker.
- **No compile-time dependency on SkyHanni/Odin.** Go through `integration/` with reflection and a fallback.
- `Optional` only as a return type, never as a method parameter.
- **Import classes.** No inline fully qualified class names in Java code; only when two classes in one file share a simple name.

## Branching workflow

- `development` is the integration branch for all feature work. Every push publishes a GitHub dev build;
  Modrinth alphas only come from `alpha-*` tags (see Releases).
- Promote `development` to `beta` when a beta is ready; `beta` publishes Modrinth beta builds.
- Workflow changes on `development` reach `beta` when `development` is promoted/merged into `beta`.
- Promote `beta` to `master` for a stable release. `master` only receives releases.
- Start every feature or fix on its own branch created from the latest `origin/development`
  (e.g. `feature/<name>`, `fix/<name>`), never from `master`.
- Open pull requests for feature branches against `development`, not `master`.
- **Backend deploy is automatic:** a push to `development` that changes `backend/`, `shared/` or the Gradle files runs
  `.github/workflows/backend-image.yml` (tests, then pushes `ghcr.io/vantrex/skysens-backend:latest`), and the server
  picks it up within minutes. Merging a backend PR is a production deploy. There is no `backend-prod` branch. See
  [docs/hosting.md](docs/hosting.md#deploying).
- If GitHub created no `PR build` run for a PR, start it by hand: `gh workflow run pr.yml --ref <branch>`
  (`workflow_dispatch`). The run is a check on the branch head commit, so it shows in `gh pr checks <n>`;
  `gh run list --workflow pr.yml --branch <branch>` lists it.
- Don't promote branches or open promotion PRs unless the user asks. Don't open or merge a
  `development` → `master` PR on your own initiative.

## Releases

Every push to `master` runs `.github/workflows/release.yml`, which publishes a new version to Modrinth
and creates a tagged GitHub release. `master` gets releases promoted from `beta`.

- The version comes from the git tags: the latest `v*` tag's patch number is bumped (`v1.0.3` → `1.0.4`).
- For a minor/major release, set `mod_version` in `gradle.properties` (e.g. `1.1.0`) in the change
  that goes to `master`; a version higher than the latest tag is released as-is.
- `.github/workflows/alpha.yml` versions development builds `<next release version>-alpha.<run number>`, e.g.
  `1.0.4-alpha.12`:
  - Every push to `development` publishes a dev build to the rolling GitHub prerelease `dev-latest` (jar plus
    `version.json`). The opt-in in-game dev auto-updater (`update/DevUpdateService`) reads it. Nothing goes to Modrinth.
    `version.json` also has a `changes` list (development's recent first-parent history, from
    `.github/scripts/dev-changes.sh`); the update prompt (`update/DevUpdateScreen`) shows the entries newer than the
    installed build as "What's new since your build", grouped by PR branch prefix like the release changelog.
  - Pushing a tag `alpha-*` on a development commit publishes that commit to Modrinth as an alpha
    (`git tag alpha-<name> origin/development && git push origin alpha-<name>`).
  - Neither creates a `v*` tag or a regular GitHub release, so they don't affect release numbering. Never name
    other tags `v…`: `release.yml` derives the version from the latest `v*` tag.
- Every push to `beta` runs `.github/workflows/beta.yml`, which publishes a beta to Modrinth
  (version type `beta`) as `<next release version>-beta.<run number>`, e.g. `1.0.4-beta.12`. Betas create
  no git tag or GitHub release, so they don't affect release numbering.
- Changelogs (Modrinth and the GitHub release) are generated by `.github/scripts/changelog.sh`: the description of the
  promotion PR (head `development`/`beta`) as release notes, then every PR merged since the last `v*` tag, grouped by
  branch prefix (`feature/`, `fix/`, other). Write user-facing release notes in the promotion PR's description.
- Modrinth dependencies are declared in the `modrinth { dependencies { } }` block in `mod/build.gradle.kts`.
