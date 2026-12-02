package de.vantrex.skysens.shared.bi.api;

import java.util.Map;

/**
 * The latest SNAPSHOT event of one {@code (member, key)}.
 *
 * @param member     UUID of the player who recorded it
 * @param key        the event key, or {@code null}
 * @param amount     the reading
 * @param occurredAt epoch millis of the reading
 * @param attributes display details of the reading, or {@code null}
 */
public record SnapshotDto(String member, String key, Double amount, Long occurredAt, Map<String, String> attributes) {
}
