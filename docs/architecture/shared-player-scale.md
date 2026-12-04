# Premium players and shared player scale (T053, per axis T058)

Premium SkySens players can share the player scale and shape they chose for themselves, so other SkySens users see
them at that size. Who is premium is decided by the backend only.

## What the user gets

Visuals > Player scale:

| Option | Key (persisted) | Default | Notes |
|---|---|---|---|
| Own scale | `visualsCategory.playerScale.selfScale` | 1 | The master: multiplies Own X, Y and Z |
| Own X / Own Y / Own Z (T058) | `selfScaleX`, `selfScaleY`, `selfScaleZ` | 1 | Width (shoulder to shoulder), height, depth (front to back), 0.1-3. Final own size per axis = Own scale x axis, clamped to 0.1-3 (the range the backend accepts), so the own render and the shared shape are always the same. With X = Y = Z = 1 everything is as before T058; configs without these keys load them as 1 |
| Other players scale | `otherPlayersScale` | 1 | Still one uniform slider |
| Share my scale | `visualsCategory.playerScale.shareOwnScale` | on | Hidden completely unless the backend said this account is premium (`@ConfigShownWhen` on `PremiumStatus`, see "Premium status" below). Shares the own shape (all three final axes) while player scaling ("Enabled") is on; turning either off clears it on the backend |
| Show shared scales of other players | `visualsCategory.playerScale.showSharedScales` | on | Everyone. Works even when player scaling is off |

Precedence when rendering:

- **Own player**: always the own shape (when player scaling is on), never the shared value.
- **Other player with a shared shape** (and "Show shared scales of other players" on): the shared shape, even when
  player scaling is off. Name tags follow the local "Scale name tags" option.
- **Everyone else**: the local "Other players scale" (when player scaling is on), as before.

How a shape is rendered (T058, `EntityScaleFeature` → `EntityScaleHelper` → `LivingEntityRendererMixin`):

- The height (final Y) is the uniform part: it goes into `LivingEntityRenderState.scale` as before, so the shadow,
  vanilla's sleeping/upside-down offsets and, with "Scale name tags" on, the name tag (position *and* size, one
  uniform factor) follow the height. With "Scale name tags" off the name tag stays at its vanilla height, as before.
- Width and depth relative to the height (X/Y, Z/Y) are applied by `LivingEntityRendererMixin` right before the
  renderer's own `scale(state, pose)`: after the body rotation, so the shape turns with the body, and before the model
  is moved down to the feet, so the feet stay on the ground. `EntityRenderFeature.multiplyModelShape` is the hook.
- The hitbox is never changed. The inventory preview stays unscaled (`EntityScaleContext`).

## Backend

Tables (migration `V3__premium_and_player_scale.sql`, schema only, no data rows):

- `premium_player (player_uuid PK, added_at)`: one row per premium player. Added and removed **by hand** in the
  database; there is no endpoint or admin UI. No foreign key to `player`, so a player can be made premium before
  their first login:

  ```sql
  INSERT INTO premium_player (player_uuid, added_at) VALUES ('<uuid with dashes>', CURRENT_TIMESTAMP);
  DELETE FROM premium_player WHERE player_uuid = '<uuid with dashes>';
  ```

- `shared_player_scale (player_uuid PK -> player, scale REAL, updated_at)`: the shared value. Only rows whose player
  is in `premium_player` are ever served, so removing premium hides the scale without touching this table.
  `V4__player_scale_axes.sql` (T058, additive) adds `scale_x`, `scale_y`, `scale_z REAL`, **nullable**: `NULL` means
  "uniform, use `scale`" (rows from before V4, or written by a backend build before T058 after a rollback, whose
  upsert doesn't know the columns). The upsert since T058 sets all four columns on every share, with
  `scale` = the geometric mean of the axes, so a uniform share from an older mod build replaces an earlier per-axis shape completely.

Endpoints (`ApiPaths`, DTOs in `shared/.../bi/api`):

| Method | Path | Login | Answer |
|---|---|---|---|
| GET | `/api/v1/me` | yes | `AccountDto { playerUuid, playerName, premium }` |
| PUT | `/api/v1/me/player-scale` | yes | `{ scale, x, y, z }`, 204. Either all three axes (builds since T058; `scale` is then ignored) or only `scale` (older builds: the same value on every axis). 403 `not_premium` unless premium; 400 `invalid_request` unless every given value is 0.1-3.0 and the axes are all there or all missing (`PlayerScaleRequest.inRange`). 30 writes per player and minute |
| DELETE | `/api/v1/me/player-scale` | yes | 204, also for non-premium players and when nothing was shared |
| GET | `/api/v1/public/player-scales` | no | `SharedPlayerScales { scales: { uuid: scale }, shapes: { uuid: { x, y, z } } }` |

### Legacy uniform scale (remove after T060)

Backward compatibility with mod builds before T058 stays for at least a few versions: they PUT a uniform `scale` and
read the uniform `scales` from the public list. All conversions live in one class, `shared/.../bi/api/LegacyUniformScale`;
the few places that must stay elsewhere are marked with the comment `legacy uniform scale, remove after T060`
(`grep -rn "remove after T060"`). Deleting the class makes the compiler list the remaining call sites. Usage tracking
of the old format is T060.

- `scales` in the list: every listed player, one uniform value for old builds: the **geometric mean** of the final
  X, Y and Z (`LegacyUniformScale.of`, cube root of x*y*z, kept within 0.1-3; derived by the backend): the uniform
  scale with the same volume. A uniform shape gives exactly its value. Name tags on new builds still follow final Y.
- Old PUT `{ scale }`: the same value on every axis. The mod still sends `scale` = the geometric mean next to the axes, so a backend
  before T058 accepts it.
- New mod, old backend (no `shapes`): falls back to `scales` (uniform).
- Database: the NOT NULL `scale` column is still written (= the geometric mean), and rows without axes read as uniform. Dropping these
  needs a migration that fills `scale_x/y/z` from `scale` first and then drops or relaxes `scale`.

#### Usage of the legacy format (T060)

`PlayerScaleService` counts every **accepted** `PUT /me/player-scale` per UTC day in memory (`LegacyScaleUsage`: no
database write per request, no UUID or name kept; players are only a salted hash in a set that is cleared at the day
change, the salt is random per process). At the first call or timer tick after midnight UTC, and at shutdown, one log
line is written:

```
Legacy player-scale usage day=2026-12-05 legacyPuts=12 legacyPlayers=3 axisPuts=140 partial=false
```

- `legacyPuts` / `legacyPlayers`: calls and distinct players with the old format (only `scale`, builds before T058).
- `axisPuts`: calls with all three axes (builds since T058). Days without any share are not logged.
- `partial=true`: written at shutdown (every deploy), so a day can have several lines; add `legacyPuts` up and take
  the largest `legacyPlayers` as a lower bound. Read them with `docker logs <backend container> | grep "Legacy player-scale usage"`
  (or the log of whatever runs the backend).
- **Not countable:** reads of the public list. The mod sends no version header and the default `Java-http-client`
  User-Agent, so an old reader looks like a new one. Premium players are the only writers, so `legacyPlayers` only
  covers premium players; non-premium old builds only read. Counting old readers needs a client change (e.g. a
  `X-SkySens-Version` header on backend requests) and only helps for builds after it ships.

Removal rule (proposal): remove the legacy code when no `legacyPuts` was logged for 14 consecutive days, and the
newest release is at least 3 versions past T058. Follow-up ticket: delete `LegacyUniformScale`, `LegacyScaleUsage` and
every `remove after T060` site, plus the DB migration described above.

The public list is built by `PlayerScaleService` from one join query at most every 30 s (and right after a write
through the API), and served from memory otherwise. It carries a strong `ETag` (hash of the content, every axis
included, so a change of the width alone is a new version; a matching
`If-None-Match` answers 304 without a body) and `Cache-Control: public, max-age=60`. A premium row changed by hand
shows within 30 s. Only premium players' scales and UUIDs are ever in it, so a modified client gains nothing: it can
only change what it renders itself.

Who is premium is **not public** (T057): the list has no `premium` field, only the scales of players who chose to
share, and the only way to learn one's own status is the authenticated `GET /me`. Builds before T057 expect a
`premium` list; they get none, treat it as empty and simply hide "Share my scale". The mod ignores a `premium` field
if an older backend still sends one.

## Mod

- `backend/SkysensBackend`, `BackendAuth`, `BackendClient`: the general backend login and HTTP client, shared with BI,
  see [bi.md#auth](bi.md#auth). Sharing works with BI off.
- `features/visuals/SharedPlayerScaleService` (started from `SkysensClient`, its own `END_CLIENT_TICK` callback, so
  it also runs outside SkyBlock):
  - **Fetch**: while in a world and either option is on, every 5 minutes (1 minute after an error) on the
    "SkySens Backend" worker thread, with `If-None-Match`. The answer becomes an immutable fastutil
    `Object2ObjectOpenHashMap<UUID, PlayerShape>` published through a volatile field (from `shapes`, else uniform
    from `scales`); shapes with an axis outside 0.1-3.0 are dropped. Failures are logged once per streak.
  - **Render**: `EntityScaleFeature` calls `shapeOf(entity.getUUID())` for `OTHER_PLAYER`: one hash lookup, no
    allocation, no network. `isActive()` is also true while "Show shared scales of other players" is on
    and the map is not empty.
  - **Share**: on the client tick, only when `PremiumStatus` says the own player is premium (the cached answer, even a
    stale one; a start without any cached answer shares nothing until the settings were opened once). The wanted value (the
    own shape, all three final axes, or "cleared") is compared per axis with what the backend has: at the start of the session that is the own
    entry of the first list, later the last value the backend accepted. A difference that stays unchanged for 2 s is
    sent (`PUT` or `DELETE`) on the worker thread, logging in through `BackendAuth` if needed (a 401 logs in again
    once). Errors back off 1 to 10 minutes; a 403 `not_premium` stops sharing for the session.
  - Known gap: with both options off at game start nothing is fetched, so a scale shared in an earlier session stays
    on the backend until one of them is turned on again (turning "Share my scale" off during a session clears it).

## Premium status (T057)

`backend/PremiumStatus` (mod) holds whether the own account is premium; it drives the "Share my scale" option, the
sharing decision and the "Premium" badge next to the title in the SkySens settings menu.

- Source: `GET /me` only (`AccountDto.premium`). Opening the settings screen calls `PremiumStatus.requestCheck()`,
  which does nothing while the cached answer is younger than 24 h; otherwise it logs in (if no valid token) and asks
  `/me` on the "SkySens Backend" worker. The option and the badge appear when the answer arrives.
- Cache: in memory per session and on disk in `SimpleKeyValueRepository` under `premium.<account uuid>` (value
  `<0|1>:<epoch ms>`), TTL 24 h. Whenever the mod logs in or renews its token (the login at game start, renewals,
  see [bi.md#auth](bi.md#auth)) `BackendAuth` notifies `PremiumStatus`, which refreshes a stale answer with that
  token, so no extra login is spent.
- At most one check in flight. After a failure (backend down, login refused) no new check for 10 minutes, however
  often the settings are opened.
- Faking the cached flag shows the option but gains nothing: the backend still answers 403 `not_premium`.

## Testing

The dev client's offline account can be made premium in the local backend's database (offline UUID =
`UUID.nameUUIDFromBytes("OfflinePlayer:" + name)`), e.g. in `sh scripts/dev-postgres.sh psql`:
`INSERT INTO premium_player VALUES ('<uuid>', now());`. The dev client sees no other real players, so the render on
other players is checked in game with a release jar.

Own shape: Visuals > Player scale, Enabled, then Own X/Y/Z in third person (F5): X widens the shoulders, Z the depth,
both turn with the body; Y makes the player taller with the feet on the ground; "Scale name tags" on moves the name tag
up with the height. The inventory preview stays unscaled.
