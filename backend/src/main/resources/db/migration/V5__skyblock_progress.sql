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
