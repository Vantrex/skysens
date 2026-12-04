package de.vantrex.skysens.backend.premium;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code premium_player} table, read only: premium players are added and removed by hand in the database. */
@Repository
public class PremiumRepository {

    private final JdbcClient jdbc;

    public PremiumRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isPremium(UUID player) {
        return jdbc.sql("SELECT COUNT(*) FROM premium_player WHERE player_uuid = :uuid")
                .param("uuid", player)
                .query(Long.class)
                .single() > 0;
    }

    /** All premium players. */
    public List<UUID> all() {
        return jdbc.sql("SELECT player_uuid FROM premium_player ORDER BY player_uuid")
                .query((rs, row) -> rs.getObject("player_uuid", UUID.class))
                .list();
    }
}
