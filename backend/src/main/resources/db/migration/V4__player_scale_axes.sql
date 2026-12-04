-- Per-axis shared player shapes (T058), see docs/architecture/shared-player-scale.md. Additive only: V3 stays as it is.
-- The nullable axes (NULL = uniform scale) are part of the legacy uniform scale, remove after T060.
--
-- The final scale per axis of the shared player model (x width, y height, z depth). Nullable on purpose: NULL means
-- "uniform, use scale". Rows written before this migration, or by a backend build before T058 (e.g. after a
-- rollback, whose upsert does not know these columns), stay valid without a backfill. A backend since T058 writes all
-- four columns on every share, with scale = the geometric mean of the axes (the uniform value for mod builds before T058).
ALTER TABLE shared_player_scale ADD COLUMN scale_x REAL;
ALTER TABLE shared_player_scale ADD COLUMN scale_y REAL;
ALTER TABLE shared_player_scale ADD COLUMN scale_z REAL;
