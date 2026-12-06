package de.vantrex.skysens.backend.networth.application.port.in;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A {@code networth.*} event the ingest just inserted (never a duplicate), as the projection needs it.
 *
 * @param profileId  profile, or {@code null} (ignored by the projection)
 * @param type       event type
 * @param occurredAt when it was recorded (after the ingest's clock skew correction)
 * @param key        {@code key}, or {@code null}
 * @param amount     {@code amount}, or {@code null}
 * @param coins      {@code coins}, or {@code null}
 * @param attributes attributes, or {@code null}
 */
public record NetworthEventInput(UUID profileId, String type, Instant occurredAt, String key, Double amount,
        Double coins, Map<String, String> attributes) {
}
