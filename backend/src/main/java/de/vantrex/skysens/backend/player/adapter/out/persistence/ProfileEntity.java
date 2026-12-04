package de.vantrex.skysens.backend.player.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** A row of {@code profile} (schema: Flyway V1). Written only by the native upsert of the adapter. */
@Entity
@Table(name = "profile")
class ProfileEntity {

    /** Primary key {@code (player_uuid, profile_id)}. */
    @Embeddable
    record Key(@Column(name = "player_uuid") UUID playerUuid, @Column(name = "profile_id") UUID profileId)
            implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "name", length = 32)
    private String name;

    @Column(name = "first_seen", nullable = false)
    private Instant firstSeen;

    @Column(name = "last_seen", nullable = false)
    private Instant lastSeen;

    protected ProfileEntity() {
    }

    Key id() {
        return id;
    }

    String name() {
        return name;
    }

    Instant firstSeen() {
        return firstSeen;
    }

    Instant lastSeen() {
        return lastSeen;
    }
}
