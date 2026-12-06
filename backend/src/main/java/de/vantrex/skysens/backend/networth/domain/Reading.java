package de.vantrex.skysens.backend.networth.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One stored networth SNAPSHOT event: a category total ({@code networth.value*}, {@code networth.soulbound*}) or a
 * container ({@code networth.container}).
 *
 * @param owner      the player who recorded it
 * @param type       event type
 * @param key        category or container key
 * @param at         {@code occurredAt}
 * @param eventId    breaks ties between readings at the same time
 * @param amount     {@code amount} (buy order value; item count for a container), or {@code null}
 * @param coins      {@code coins} (insta buy value; buy order value for a container), or {@code null}
 * @param attributes attributes, or {@code null} when not read
 */
public record Reading(UUID owner, String type, String key, Instant at, UUID eventId, Double amount, Double coins,
        Map<String, String> attributes) {

    /** Whether this reading is newer than {@code other} (time, then event id). */
    public boolean newerThan(Reading other) {
        int byTime = at.compareTo(other.at);
        return byTime != 0 ? byTime > 0 : eventId.compareTo(other.eventId) > 0;
    }
}
