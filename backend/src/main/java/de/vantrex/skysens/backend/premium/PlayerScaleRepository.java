package de.vantrex.skysens.backend.premium;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code shared_player_scale} table. */
@Repository
public class PlayerScaleRepository {

    private final JdbcClient jdbc;

    public PlayerScaleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A shared scale. */
    public record SharedScale(UUID player, float scale) {
    }

    /** Sets the player's shared scale. The player must exist in {@code player}. */
    public void put(UUID player, float scale, Instant at) {
        OffsetDateTime updated = OffsetDateTime.ofInstant(at, ZoneOffset.UTC);
        if (update(player, scale, updated) > 0) {
            return;
        }
        int inserted = jdbc.sql("INSERT INTO shared_player_scale (player_uuid, scale, updated_at) "
                        + "VALUES (:uuid, :scale, :at) ON CONFLICT DO NOTHING")
                .param("uuid", player)
                .param("scale", scale)
                .param("at", updated)
                .update();
        if (inserted == 0) {
            // Inserted concurrently by another request of the same player; this later value wins.
            update(player, scale, updated);
        }
    }

    private int update(UUID player, float scale, OffsetDateTime at) {
        return jdbc.sql("UPDATE shared_player_scale SET scale = :scale, updated_at = :at WHERE player_uuid = :uuid")
                .param("uuid", player)
                .param("scale", scale)
                .param("at", at)
                .update();
    }

    /** Stops sharing; returns whether a scale was shared. */
    public boolean delete(UUID player) {
        return jdbc.sql("DELETE FROM shared_player_scale WHERE player_uuid = :uuid")
                .param("uuid", player)
                .update() > 0;
    }

    /** The shared scales of players who are premium now. */
    public List<SharedScale> premiumScales() {
        return jdbc.sql("SELECT s.player_uuid, s.scale FROM shared_player_scale s "
                        + "JOIN premium_player p ON p.player_uuid = s.player_uuid ORDER BY s.player_uuid")
                .query((rs, row) -> new SharedScale(rs.getObject("player_uuid", UUID.class), rs.getFloat("scale")))
                .list();
    }
}
