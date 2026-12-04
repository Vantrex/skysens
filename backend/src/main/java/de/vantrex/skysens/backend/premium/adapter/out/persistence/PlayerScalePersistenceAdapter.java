package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import de.vantrex.skysens.backend.premium.application.port.out.PlayerScaleRepository;
import de.vantrex.skysens.backend.premium.domain.SharedScale;
import de.vantrex.skysens.shared.bi.api.LegacyUniformScale;
import de.vantrex.skysens.shared.bi.api.PlayerShape;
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

    /**
     * Native: one atomic statement, so two concurrent requests of the same player never fail on the key. Sets every
     * column, so a uniform share (older mod build) replaces an earlier per-axis shape completely.
     */
    @Override
    public void put(UUID player, PlayerShape shape, Instant at) {
        jdbc.sql("INSERT INTO shared_player_scale (player_uuid, scale, scale_x, scale_y, scale_z, updated_at) "
                        + "VALUES (:uuid, :scale, :x, :y, :z, :at) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET scale = EXCLUDED.scale, "
                        + "scale_x = EXCLUDED.scale_x, scale_y = EXCLUDED.scale_y, scale_z = EXCLUDED.scale_z, "
                        + "updated_at = EXCLUDED.updated_at")
                .param("uuid", player)
                // legacy uniform scale, remove after T060 (NOT NULL column, also what a rolled-back backend serves)
                .param("scale", LegacyUniformScale.of(shape))
                .param("x", shape.x())
                .param("y", shape.y())
                .param("z", shape.z())
                .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
                .update();
    }

    @Override
    public boolean delete(UUID player) {
        return scales.deleteByPlayer(player) > 0;
    }

    @Override
    public List<SharedScale> premiumScales() {
        return scales.findPremium().stream().map(s -> new SharedScale(s.uuid(), s.shape())).toList();
    }
}
