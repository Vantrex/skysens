package de.vantrex.skysens.backend.query.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One SNAPSHOT event.
 *
 * @param member     who recorded it
 * @param type       event type
 * @param key        {@code key}, or {@code null}
 * @param at         {@code occurredAt}
 * @param eventId    event id (breaks ties)
 * @param amount     {@code amount}, or {@code null}
 * @param coins      {@code coins}, or {@code null}
 * @param attributes attributes, or {@code null} (also when not asked for)
 */
public record SnapshotReading(UUID member, String type, String key, Instant at, UUID eventId, Double amount,
        Double coins, Map<String, String> attributes) {
}
