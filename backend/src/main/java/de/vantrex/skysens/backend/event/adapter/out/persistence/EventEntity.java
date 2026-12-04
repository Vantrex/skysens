package de.vantrex.skysens.backend.event.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * A row of {@code event} (schema: Flyway V1), mapped for the JPQL reads and deletes of the event feature. Rows are
 * only inserted by the native idempotent insert of {@link EventPersistenceAdapter}.
 */
@Entity
@Table(name = "event")
class EventEntity {

    /** Primary key {@code (player_uuid, event_id)}: the idempotency key of the ingest. */
    @Embeddable
    record Key(@Column(name = "player_uuid") UUID playerUuid, @Column(name = "event_id") UUID eventId)
            implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "profile_id")
    private UUID profileId;

    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    @Column(name = "type", nullable = false, length = 64)
    private String type;

    @Column(name = "kind", nullable = false, length = 16)
    private String kind;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "island", length = 64)
    private String island;

    @Column(name = "zone", length = 64)
    private String zone;

    @Column(name = "event_key", length = 128)
    private String key;

    @Column(name = "amount")
    private Double amount;

    @Column(name = "coins")
    private Double coins;

    @Column(name = "source", nullable = false, length = 32)
    private String source;

    /** JSON object as text, display only. */
    @Column(name = "attributes", columnDefinition = "text")
    private String attributes;

    @Column(name = "schema_version", nullable = false)
    private int schemaVersion;

    @Column(name = "clock_adjusted", nullable = false)
    private boolean clockAdjusted;

    protected EventEntity() {
    }
}
