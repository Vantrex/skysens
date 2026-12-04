package de.vantrex.skysens.backend.query.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * The {@code event} table as the query feature reads it: a read-only mapping for the JPQL queries (totals, breakdown,
 * event pages). The event feature owns the table and writes it; this entity never does.
 */
@Entity
@Immutable
@Table(name = "event")
@IdClass(EventView.Key.class)
class EventView {

    /** Column name to field name, for {@link ScopeSql#jpql}. */
    private static final Map<String, String> FIELDS = Map.of("player_uuid", "playerUuid", "profile_id", "profileId",
            "occurred_at", "occurredAt", "type", "type", "attributes", "attributes");

    /** Primary key {@code (player_uuid, event_id)}. */
    static class Key implements Serializable {
        private UUID playerUuid;
        private UUID eventId;

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerUuid, k.playerUuid) && Objects.equals(eventId, k.eventId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerUuid, eventId);
        }
    }

    @Id
    @Column(name = "player_uuid")
    UUID playerUuid;

    @Id
    @Column(name = "event_id")
    UUID eventId;

    @Column(name = "profile_id")
    UUID profileId;

    @Column(name = "session_id", nullable = false)
    UUID sessionId;

    @Column(name = "type", nullable = false, length = 64)
    String type;

    @Column(name = "kind", nullable = false, length = 16)
    String kind;

    @Column(name = "occurred_at", nullable = false)
    Instant occurredAt;

    @Column(name = "received_at", nullable = false)
    Instant receivedAt;

    @Column(name = "duration_ms")
    Long durationMs;

    @Column(name = "island", length = 64)
    String island;

    @Column(name = "zone", length = 64)
    String zone;

    @Column(name = "event_key", length = 128)
    String key;

    @Column(name = "amount")
    Double amount;

    @Column(name = "coins")
    Double coins;

    @Column(name = "source", nullable = false, length = 32)
    String source;

    @Column(name = "attributes", columnDefinition = "text")
    String attributes;

    @Column(name = "schema_version", nullable = false)
    int schemaVersion;

    @Column(name = "clock_adjusted", nullable = false)
    boolean clockAdjusted;

    protected EventView() {
    }

    static String field(String column) {
        String field = FIELDS.get(column);
        if (field == null) {
            throw new IllegalArgumentException("No JPQL field for column " + column);
        }
        return field;
    }
}
