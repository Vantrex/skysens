-- Premium players and shared player scales (T053), see docs/architecture/shared-player-scale.md. Common SQL subset
-- (H2 MODE=PostgreSQL, PostgreSQL). Table and column names are persisted names: change them only with a new
-- migration, never by editing this file.

-- One row = the player is premium. Rows are added and removed by hand in the database (no endpoint, no seed data):
--   INSERT INTO premium_player (player_uuid, added_at) VALUES ('<uuid with dashes>', CURRENT_TIMESTAMP);
-- No foreign key to player: a player can be made premium before their first login.
CREATE TABLE premium_player (
    player_uuid   UUID PRIMARY KEY,
    added_at      TIMESTAMP WITH TIME ZONE NOT NULL
);

-- The player scale a player shares (PUT/DELETE /me/player-scale). Only rows whose player is in premium_player are
-- ever served, so taking premium away hides the scale without touching this table.
CREATE TABLE shared_player_scale (
    player_uuid   UUID PRIMARY KEY REFERENCES player (player_uuid),
    scale         REAL NOT NULL,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL
);
