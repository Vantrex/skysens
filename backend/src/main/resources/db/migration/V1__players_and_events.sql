-- Schema v1 of docs/architecture/bi.md#database. Common SQL subset: runs on H2 (MODE=PostgreSQL) and PostgreSQL.
-- Table and column names are persisted names: change them only with a new migration, never by editing this file.

CREATE TABLE player (
    player_uuid   UUID PRIMARY KEY,
    name          VARCHAR(32) NOT NULL,
    first_seen    TIMESTAMP WITH TIME ZONE NOT NULL,
    last_seen     TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE profile (
    player_uuid   UUID NOT NULL REFERENCES player (player_uuid),
    profile_id    UUID NOT NULL,
    name          VARCHAR(32),
    first_seen    TIMESTAMP WITH TIME ZONE NOT NULL,
    last_seen     TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (player_uuid, profile_id)
);

CREATE TABLE event (
    player_uuid    UUID NOT NULL REFERENCES player (player_uuid),
    event_id       UUID NOT NULL,
    profile_id     UUID,
    session_id     UUID NOT NULL,
    type           VARCHAR(64) NOT NULL,
    kind           VARCHAR(16) NOT NULL,
    occurred_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    received_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    duration_ms    BIGINT,
    island         VARCHAR(64),
    zone           VARCHAR(64),
    event_key      VARCHAR(128),
    amount         DOUBLE PRECISION,
    coins          DOUBLE PRECISION,
    source         VARCHAR(32) NOT NULL,
    attributes     TEXT,
    schema_version INT NOT NULL,
    clock_adjusted BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (player_uuid, event_id)
);
CREATE INDEX event_profile_type_time ON event (player_uuid, profile_id, type, occurred_at);
CREATE INDEX event_profile_time ON event (profile_id, occurred_at);
