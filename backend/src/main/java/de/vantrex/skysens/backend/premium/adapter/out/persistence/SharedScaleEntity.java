package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import de.vantrex.skysens.shared.bi.api.LegacyUniformScale;
import de.vantrex.skysens.shared.bi.api.PlayerShape;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A row of {@code shared_player_scale} (schema: Flyway V3, axes V4). Written only by the native upsert of the adapter.
 */
@Entity
@Table(name = "shared_player_scale")
class SharedScaleEntity {

    @Id
    @Column(name = "player_uuid")
    private UUID uuid;

    /** {@code REAL} in the schema (Hibernate's schema validation treats float and real as the same type). */
    @Column(name = "scale", nullable = false)
    private float scale;

    /** Per-axis shape (V4, T058); {@code null} in rows written before it: uniform, use {@link #scale}. */
    @Column(name = "scale_x")
    private Float scaleX;

    @Column(name = "scale_y")
    private Float scaleY;

    @Column(name = "scale_z")
    private Float scaleZ;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SharedScaleEntity() {
    }

    UUID uuid() {
        return uuid;
    }

    /** The shared shape; uniform ({@link #scale} on every axis) unless all three axes are stored. */
    PlayerShape shape() {
        if (scaleX == null || scaleY == null || scaleZ == null) {
            // legacy uniform scale, remove after T060 (rows from before V4 or from a rolled-back backend; dropping
            // this needs a migration that fills the axes from scale first)
            return LegacyUniformScale.shape(scale);
        }
        return new PlayerShape(scaleX, scaleY, scaleZ);
    }
}
