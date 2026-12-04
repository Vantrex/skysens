# Premium players and shared player scale (T053)

Premium SkySens players can share the player scale they chose for themselves ("Own scale"), so other SkySens users
see them at that size. Who is premium is decided by the backend only.

## What the user gets

Visuals > Player scale has two new options:

| Option | Key (persisted) | Default | Notes |
|---|---|---|---|
| Share my scale | `visualsCategory.playerScale.shareOwnScale` | on | Hidden completely unless the backend said this account is premium (`@ConfigShownWhen` on `PremiumStatus`, see "Premium status" below). Shares "Own scale" while player scaling ("Enabled") is on; turning either off clears it on the backend |
| Show shared scales of other players | `visualsCategory.playerScale.showSharedScales` | on | Everyone. Works even when player scaling is off |

Precedence when rendering:

- **Own player**: always "Own scale" (when player scaling is on), never the shared value.
- **Other player with a shared scale** (and "Show shared scales of other players" on): the shared scale, even when
  player scaling is off. Name tags follow the local "Scale name tags" option.
- **Everyone else**: the local "Other players scale" (when player scaling is on), as before.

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

Endpoints (`ApiPaths`, DTOs in `shared/.../bi/api`):

| Method | Path | Login | Answer |
|---|---|---|---|
| GET | `/api/v1/me` | yes | `AccountDto { playerUuid, playerName, premium }` |
| PUT | `/api/v1/me/player-scale` | yes | `{ scale }`, 204. 403 `not_premium` unless premium; 400 `invalid_request` unless 0.1 <= scale <= 3.0 (`PlayerScaleRequest.isValid`). 30 writes per player and minute |
| DELETE | `/api/v1/me/player-scale` | yes | 204, also for non-premium players and when nothing was shared |
| GET | `/api/v1/public/player-scales` | no | `SharedPlayerScales { scales: { uuid: scale } }` |

The public list is built by `PlayerScaleService` from one join query at most every 30 s (and right after a write
through the API), and served from memory otherwise. It carries a strong `ETag` (hash of the content; a matching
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
    `Object2FloatOpenHashMap<UUID>` (default `NaN`) published through a volatile field; values outside 0.1-3.0 are
    dropped. Failures are logged once per streak.
  - **Render**: `EntityScaleFeature` calls `scaleOf(entity.getUUID())` for `OTHER_PLAYER`: one hash lookup, no
    boxing, no allocation, no network. `isActive()` is also true while "Show shared scales of other players" is on
    and the map is not empty.
  - **Share**: on the client tick, only when `PremiumStatus` says the own player is premium (the cached answer, even a
    stale one; a start without any cached answer shares nothing until the settings were opened once). The wanted value ("Own
    scale", clamped, or "cleared") is compared with what the backend has: at the start of the session that is the own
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
  `<0|1>:<epoch ms>`), TTL 24 h. Whenever the mod logs in anyway (BI, sharing) `BackendAuth` notifies
  `PremiumStatus`, which refreshes a stale answer with that token, so no extra login is spent.
- At most one check in flight. After a failure (backend down, login refused) no new check for 10 minutes, however
  often the settings are opened.
- Faking the cached flag shows the option but gains nothing: the backend still answers 403 `not_premium`.

## Testing

The dev client's offline account can be made premium in the local backend's database (offline UUID =
`UUID.nameUUIDFromBytes("OfflinePlayer:" + name)`), e.g. in `sh scripts/dev-postgres.sh psql`:
`INSERT INTO premium_player VALUES ('<uuid>', now());`. The dev client sees no other real players, so the render on
other players is checked in game with a release jar.
