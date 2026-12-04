package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import de.vantrex.skysens.backend.progress.application.port.out.ProgressStore;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.backend.progress.domain.StoredProgress;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** The {@code skyblock_progress} table: reads, touches and deletes through JPA, the upsert as native SQL. */
@Repository
class ProgressPersistenceAdapter implements ProgressStore {

    private static final Logger LOG = LoggerFactory.getLogger(ProgressPersistenceAdapter.class);

    private final SkyblockProgressJpaRepository rows;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    ProgressPersistenceAdapter(SkyblockProgressJpaRepository rows, JdbcClient jdbc, JsonMapper json) {
        this.rows = rows;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<StoredProgress> read(UUID player, Instant now) {
        Optional<SkyblockProgressEntity> row = rows.findById(player);
        if (row.isEmpty()) {
            return Optional.empty();
        }
        rows.touch(player, now);
        try {
            ProgressJson stored = json.readValue(row.get().data(), ProgressJson.class);
            if (stored == null || stored.v() != ProgressJson.VERSION || stored.profiles() == null) {
                return Optional.empty();
            }
            return Optional.of(new StoredProgress(stored.profiles(), row.get().fetchedAt()));
        } catch (JacksonException e) {
            LOG.warn("Unreadable skyblock_progress row, fetched again: {}", e.getOriginalMessage());
            return Optional.empty();
        }
    }

    /** Native: one atomic statement, safe against a concurrent delete or a second fetch. */
    @Override
    public void save(UUID player, List<SkyblockProfile> profiles, Instant fetchedAt) {
        String data = json.writeValueAsString(new ProgressJson(ProgressJson.VERSION, profiles));
        jdbc.sql("INSERT INTO skyblock_progress (player_uuid, fetched_at, last_read_at, data) "
                        + "VALUES (:uuid, :at, :at, CAST(:data AS jsonb)) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET fetched_at = EXCLUDED.fetched_at, "
                        + "last_read_at = EXCLUDED.last_read_at, data = EXCLUDED.data")
                .param("uuid", player)
                .param("at", OffsetDateTime.ofInstant(fetchedAt, ZoneOffset.UTC))
                .param("data", data)
                .update();
    }

    @Override
    public void delete(UUID player) {
        rows.deleteByPlayer(player);
    }

    @Override
    public int deleteUnreadBefore(Instant before) {
        return rows.deleteUnreadBefore(before);
    }
}
