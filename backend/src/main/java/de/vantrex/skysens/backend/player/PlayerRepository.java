package de.vantrex.skysens.backend.player;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code player} table. Plain SQL that runs on H2 (PostgreSQL mode) and PostgreSQL. */
@Repository
public class PlayerRepository {

    private final JdbcClient jdbc;

    public PlayerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A stored player. */
    public record Player(UUID uuid, String name, OffsetDateTime firstSeen, OffsetDateTime lastSeen) {
    }

    /**
     * Inserts the player, or updates its name and {@code last_seen} if it exists. Safe inside a caller's transaction:
     * a concurrent insert of the same player is absorbed by {@code ON CONFLICT DO NOTHING} (no conflict target, see
     * {@link de.vantrex.skysens.backend.event.EventRepository}) instead of failing the statement, which on PostgreSQL
     * would abort the whole transaction.
     */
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

    public Optional<Player> find(UUID uuid) {
        return jdbc.sql("SELECT player_uuid, name, first_seen, last_seen FROM player WHERE player_uuid = :uuid")
                .param("uuid", uuid)
                .query((rs, row) -> new Player(
                        rs.getObject("player_uuid", UUID.class),
                        rs.getString("name"),
                        rs.getObject("first_seen", OffsetDateTime.class),
                        rs.getObject("last_seen", OffsetDateTime.class)))
                .optional();
    }
}
