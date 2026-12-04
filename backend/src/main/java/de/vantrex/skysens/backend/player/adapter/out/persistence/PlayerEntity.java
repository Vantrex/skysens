package de.vantrex.skysens.backend.player.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A row of {@code player} (schema: Flyway V1). Written only by the native upsert of the adapter. */
@Entity
@Table(name = "player")
class PlayerEntity {

    @Id
    @Column(name = "player_uuid")
    private UUID uuid;

    @Column(name = "name", nullable = false, length = 32)
    private String name;

    @Column(name = "first_seen", nullable = false)
    private Instant firstSeen;

    @Column(name = "last_seen", nullable = false)
    private Instant lastSeen;

    protected PlayerEntity() {
    }

    UUID uuid() {
        return uuid;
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
