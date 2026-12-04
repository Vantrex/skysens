package de.vantrex.skysens.backend.player.adapter.out.persistence;

import de.vantrex.skysens.backend.player.application.port.out.PlayerRepository;
import de.vantrex.skysens.backend.player.domain.Player;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code player} table. */
@Repository
class PlayerPersistenceAdapter implements PlayerRepository {

    private final JdbcClient jdbc;

    PlayerPersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * A concurrent insert of the same player is absorbed by {@code ON CONFLICT DO NOTHING} (no conflict target, see
     * the event adapter) instead of failing the statement, which on PostgreSQL would abort the whole transaction.
     */
    @Override
    public void upsert(UUID uuid, String name, Instant seenAt) {
        OffsetDateTime seen = OffsetDateTime.ofInstant(seenAt, ZoneOffset.UTC);
        if (update(uuid, name, seen) > 0) {
            return;
        }
        int inserted = jdbc.sql("INSERT INTO player (player_uuid, name, first_seen, last_seen) "
                        + "VALUES (:uuid, :name, :seen, :seen) ON CONFLICT DO NOTHING")
                .param("uuid", uuid)
                .param("name", name)
                .param("seen", seen)
                .update();
        if (inserted == 0) {
            // Inserted concurrently by another request of the same player.
            update(uuid, name, seen);
        }
    }

    private int update(UUID uuid, String name, OffsetDateTime seen) {
        return jdbc.sql("UPDATE player SET name = :name, last_seen = :seen WHERE player_uuid = :uuid")
                .param("uuid", uuid)
                .param("name", name)
                .param("seen", seen)
                .update();
    }

    @Override
    public Optional<Player> find(UUID uuid) {
        return jdbc.sql("SELECT player_uuid, name, first_seen, last_seen FROM player WHERE player_uuid = :uuid")
                .param("uuid", uuid)
                .query((rs, row) -> new Player(
                        rs.getObject("player_uuid", UUID.class),
                        rs.getString("name"),
                        rs.getObject("first_seen", OffsetDateTime.class).toInstant(),
                        rs.getObject("last_seen", OffsetDateTime.class).toInstant()))
                .optional();
    }

    @Override
    public Map<UUID, String> names(Collection<UUID> uuids) {
        Map<UUID, String> names = new HashMap<>();
        jdbc.sql("SELECT player_uuid, name FROM player WHERE player_uuid IN (:uuids)")
                .param("uuids", uuids)
                .query(rs -> {
                    names.put(rs.getObject("player_uuid", UUID.class), rs.getString("name"));
                });
        return names;
    }
}
