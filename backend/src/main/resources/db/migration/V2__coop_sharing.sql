-- Co-op sharing (T011), see docs/architecture/bi.md#co-op-sharing. Common SQL subset (H2 MODE=PostgreSQL, PostgreSQL).
-- Table and column names are persisted names: change them only with a new migration, never by editing this file.

-- One row = owner_uuid lets member_uuid read the owner's events of profile_id. Only the owner writes their rows
-- (PUT /coop/{profileId}/share replaces them); readers can never add themselves.
CREATE TABLE coop_share (
    profile_id    UUID NOT NULL,
    owner_uuid    UUID NOT NULL REFERENCES player (player_uuid),
    member_uuid   UUID NOT NULL,
    member_name   VARCHAR(16) NOT NULL,
    granted_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (profile_id, owner_uuid, member_uuid)
);
-- "who shares profile P with me": the read path of every co-op query
CREATE INDEX coop_share_member ON coop_share (member_uuid, profile_id);
