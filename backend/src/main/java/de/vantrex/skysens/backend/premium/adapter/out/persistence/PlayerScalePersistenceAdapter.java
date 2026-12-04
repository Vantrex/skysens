package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import de.vantrex.skysens.backend.premium.application.port.out.PlayerScaleRepository;
import de.vantrex.skysens.backend.premium.domain.SharedScale;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code shared_player_scale} table: reads and deletes through JPA, the upsert as native SQL. */
@Repository
class PlayerScalePersistenceAdapter implements PlayerScaleRepository {

    private final SharedScaleJpaRepository scales;
    private final JdbcClient jdbc;

    PlayerScalePersistenceAdapter(SharedScaleJpaRepository scales, JdbcClient jdbc) {
        this.scales = scales;
        this.jdbc = jdbc;
    }

    /** Native: one atomic statement, so two concurrent requests of the same player never fail on the key. */
    @Override
    public void put(UUID player, float scale, Instant at) {
        jdbc.sql("INSERT INTO shared_player_scale (player_uuid, scale, updated_at) VALUES (:uuid, :scale, :at) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET scale = EXCLUDED.scale, "
                        + "updated_at = EXCLUDED.updated_at")
                .param("uuid", player)
                .param("scale", scale)
                .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
                .update();
    }

    @Override
    public boolean delete(UUID player) {
        return scales.deleteByPlayer(player) > 0;
    }

    @Override
    public List<SharedScale> premiumScales() {
        return scales.findPremium().stream().map(s -> new SharedScale(s.uuid(), s.scale())).toList();
    }
}
