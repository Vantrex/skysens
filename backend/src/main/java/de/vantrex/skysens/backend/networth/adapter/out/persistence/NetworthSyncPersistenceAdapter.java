package de.vantrex.skysens.backend.networth.adapter.out.persistence;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.networth.application.port.out.NetworthSyncStore;
import de.vantrex.skysens.backend.networth.domain.SyncState;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The {@code networth_sync} table. The projection's read and upsert are native: they run inside the ingest's
 * transaction under a savepoint, where a JPA entity in the persistence context would neither see the native upserts
 * nor be rolled back with the savepoint. The read endpoints and deletes use JPA.
 */
@Repository
class NetworthSyncPersistenceAdapter implements NetworthSyncStore {

    private final NetworthSyncJpaRepository rows;
    private final JdbcClient jdbc;

    NetworthSyncPersistenceAdapter(NetworthSyncJpaRepository rows, JdbcClient jdbc) {
        this.rows = rows;
        this.jdbc = jdbc;
    }

    @Override
    public SyncState find(UUID player, UUID profile) {
        return jdbc.sql("SELECT seq, out_of_sync_since, error_seq, last_full_at, last_reading_at FROM networth_sync "
                        + "WHERE player_uuid = :player AND profile_id = :profile")
                .param("player", player)
                .param("profile", profile)
                .query((rs, n) -> new SyncState(longOrNull(rs, "seq"), instant(rs, "out_of_sync_since"),
                        longOrNull(rs, "error_seq"), instant(rs, "last_full_at"), instant(rs, "last_reading_at")))
                .optional()
                .orElse(SyncState.NONE);
    }

    @Override
    public Map<UUID, SyncState> find(List<UUID> owners, UUID profile) {
        Map<UUID, SyncState> out = new HashMap<>();
        for (NetworthSyncEntity row : rows.findOwners(owners, profile)) {
            out.put(row.id().playerUuid(), new SyncState(row.seq(), row.outOfSyncSince(), row.errorSeq(),
                    row.lastFullAt(), row.lastReadingAt()));
        }
        return out;
    }

    /** Native: one atomic insert-or-update (JPA has none). */
    @Override
    public void save(UUID player, UUID profile, SyncState state) {
        jdbc.sql("INSERT INTO networth_sync (player_uuid, profile_id, seq, out_of_sync_since, error_seq, last_full_at, "
                        + "last_reading_at) VALUES (:player, :profile, :seq, :since, :error, :full, :reading) "
                        + "ON CONFLICT (player_uuid, profile_id) DO UPDATE SET seq = EXCLUDED.seq, "
                        + "out_of_sync_since = EXCLUDED.out_of_sync_since, error_seq = EXCLUDED.error_seq, "
                        + "last_full_at = EXCLUDED.last_full_at, last_reading_at = EXCLUDED.last_reading_at")
                .param("player", player)
                .param("profile", profile)
                .param("seq", state.seq())
                .param("since", utc(state.outOfSyncSince()))
                .param("error", state.errorSeq())
                .param("full", utc(state.lastFullAt()))
                .param("reading", utc(state.lastReadingAt()))
                .update();
    }

    @Override
    public void delete(UUID player, ProfileFilter filter) {
        switch (filter) {
            case ProfileFilter.Any any -> rows.deleteByPlayer(player);
            case ProfileFilter.Id id -> rows.deleteByPlayerAndProfile(player, id.profileId());
            case ProfileFilter.Unknown unknown -> {
            }
        }
    }

    private static Long longOrNull(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
