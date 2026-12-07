-- Networth (T074/T079), see docs/architecture/networth.md. PostgreSQL. Table and column names are persisted names:
-- change them only with a new migration, never by editing this file.

-- The current item set per player and profile: a projection of the networth.item events, written on ingest. Never
-- pruned by age (the events are, after 90 days); DELETE /me/data removes the rows.
CREATE TABLE networth_item (
    player_uuid   UUID NOT NULL REFERENCES player (player_uuid),
    profile_id    UUID NOT NULL,
    identity      VARCHAR(64) NOT NULL,
    item_id       VARCHAR(128),
    name          VARCHAR(256),
    container     VARCHAR(64),
    count         BIGINT NOT NULL,
    value_bo      DOUBLE PRECISION NOT NULL,
    value_ib      DOUBLE PRECISION NOT NULL,
    value_nc_bo   DOUBLE PRECISION NOT NULL,
    value_nc_ib   DOUBLE PRECISION NOT NULL,
    soulbound_bo  DOUBLE PRECISION NOT NULL,
    soulbound_ib  DOUBLE PRECISION NOT NULL,
    soulbound     BOOLEAN NOT NULL,
    cosmetic      BOOLEAN NOT NULL,
    unpriced      BOOLEAN NOT NULL,
    level         INT,
    last_seq      BIGINT NOT NULL,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (player_uuid, profile_id, identity)
);
CREATE INDEX networth_item_value ON networth_item (profile_id, player_uuid, value_bo DESC);

-- Sync state of the item set per player and profile: the last applied reading and whether the set is complete.
CREATE TABLE networth_sync (
    player_uuid        UUID NOT NULL REFERENCES player (player_uuid),
    profile_id         UUID NOT NULL,
    seq                BIGINT,
    out_of_sync_since  TIMESTAMP WITH TIME ZONE,
    error_seq          BIGINT,
    last_full_at       TIMESTAMP WITH TIME ZONE,
    last_reading_at    TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY (player_uuid, profile_id)
);

-- The daily 90-day prune of networth.item and networth.reading events reads only these rows.
CREATE INDEX event_networth_items_time ON event (occurred_at) WHERE type IN ('networth.item', 'networth.reading');
