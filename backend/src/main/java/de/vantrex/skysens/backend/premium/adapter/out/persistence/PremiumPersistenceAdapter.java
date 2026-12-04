package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import de.vantrex.skysens.backend.premium.application.port.out.PremiumRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code premium_player} table, read only. */
@Repository
class PremiumPersistenceAdapter implements PremiumRepository {

    private final JdbcClient jdbc;

    PremiumPersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean isPremium(UUID player) {
        return jdbc.sql("SELECT COUNT(*) FROM premium_player WHERE player_uuid = :uuid")
                .param("uuid", player)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public List<UUID> all() {
        return jdbc.sql("SELECT player_uuid FROM premium_player ORDER BY player_uuid")
                .query((rs, row) -> rs.getObject("player_uuid", UUID.class))
                .list();
    }
}
