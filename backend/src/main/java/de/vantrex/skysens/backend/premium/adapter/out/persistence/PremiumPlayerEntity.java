package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** A row of {@code premium_player} (schema: Flyway V3). Read only: premium players are managed by hand. */
@Entity
@Immutable
@Table(name = "premium_player")
class PremiumPlayerEntity {

    @Id
    @Column(name = "player_uuid")
    private UUID uuid;

    @Column(name = "added_at", nullable = false)
    private Instant addedAt;

    protected PremiumPlayerEntity() {
    }
}
