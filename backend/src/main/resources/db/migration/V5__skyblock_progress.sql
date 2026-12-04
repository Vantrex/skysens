-- T063: the latest Hypixel fetch of collections and crafted minions per player (docs/architecture/bi.md#collections-and-minions).
-- A cache, not history: one row per player, overwritten by each fetch (Hypixel's API policy forbids building a history
-- from polled player data). No foreign key to player: the row is only ever written for a logged-in player, and it is
-- removed by DELETE /me/data and after the retention without reads.
CREATE TABLE skyblock_progress (
    player_uuid   UUID PRIMARY KEY,
    fetched_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    last_read_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    data          JSONB NOT NULL                 -- the extracted profiles, versioned: { "v": 1, "profiles": [...] }
);
CREATE INDEX skyblock_progress_last_read ON skyblock_progress (last_read_at);

-- The latest fetch per profile, written with every player fetch: co-op members asking for the same profile within the
-- refresh interval reuse it instead of costing their own Hypixel request. Only reused within the refresh interval and
-- deleted after it; also deleted for every profile a player is a member of when that player deletes their data.
CREATE TABLE skyblock_profile_cache (
    profile_id    UUID PRIMARY KEY,
    fetched_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    data          JSONB NOT NULL                 -- one profile: { "v": 1, "profile": {...} }
);
CREATE INDEX skyblock_profile_cache_fetched ON skyblock_profile_cache (fetched_at);

-- Hypixel's keyless resource lists (collections, minion types), so a restart (every deploy) doesn't load them again
-- within their time to live.
CREATE TABLE hypixel_resource_cache (
    name          VARCHAR(32) PRIMARY KEY,       -- 'catalogs'
    fetched_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    data          JSONB NOT NULL
);
