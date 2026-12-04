package de.vantrex.skysens.backend.event.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A stored event: the envelope of {@code docs/architecture/bi.md#event-model} plus who sent it and when it arrived.
 * {@code attributes} is {@code null} when the event has none (never empty).
 */
public record EventRecord(UUID playerUuid, UUID eventId, UUID profileId, UUID sessionId, String type, String kind,
        Instant occurredAt, Instant receivedAt, Long durationMs, String island, String zone, String key,
        Double amount, Double coins, String source, Map<String, String> attributes, int schemaVersion,
        boolean clockAdjusted) {
}
