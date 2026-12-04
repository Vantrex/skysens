package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A row of {@code shared_player_scale} (schema: Flyway V3). Written only by the native upsert of the adapter. */
@Entity
@Table(name = "shared_player_scale")
class SharedScaleEntity {

    @Id
    @Column(name = "player_uuid")
    private UUID uuid;

    /** {@code REAL} in the schema (Hibernate's schema validation treats float and real as the same type). */
    @Column(name = "scale", nullable = false)
    private float scale;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SharedScaleEntity() {
    }

    UUID uuid() {
        return uuid;
    }

    float scale() {
        return scale;
    }
}
