package de.vantrex.skysens.shared.bi.api;

import java.util.Map;

/**
 * One BI event, the generic envelope of {@code docs/architecture/bi.md#envelope-eventdto}. The player is not part of
 * it: the backend takes it from the token. Check an event with
 * {@link de.vantrex.skysens.shared.bi.event.EventValidator} before queueing it.
 *
 * @param eventId    random UUID made by the client when recording; the idempotency key
 * @param type       dotted lowercase type, a constant of {@link de.vantrex.skysens.shared.bi.event.EventTypes}
 * @param kind       name of an {@link de.vantrex.skysens.shared.bi.event.EventKind} (a string, so an unknown kind
 *                   rejects one event instead of the whole batch)
 * @param occurredAt epoch millis on the client clock when it happened (a SPAN: when it ended)
 * @param durationMs SPAN only: length of the span ending at {@code occurredAt}; {@code null} for other kinds
 * @param profileId  SkyBlock profile UUID, {@code null} while the profile isn't known
 * @param sessionId  UUID of the game session (SkyBlock join to quit)
 * @param island     Hypixel Mod API {@code mode} of the island, or {@code null}
 * @param zone       sidebar zone name, or {@code null}
 * @param key        the event's one generic dimension (item id, activity, skill, ...), or {@code null}
 * @param amount     generic measure (DELTA: the change, SNAPSHOT: the absolute value), or {@code null}
 * @param coins      coin value from the player's point of view, {@code +} gained, {@code -} spent, or {@code null}
 * @param source     who produced the value, one of {@link de.vantrex.skysens.shared.bi.event.EventSources}
 * @param attributes display-only details, keys from {@link de.vantrex.skysens.shared.bi.event.AttributeKeys}, or
 *                   {@code null}
 */
public record EventDto(
        String eventId,
        String type,
        String kind,
        Long occurredAt,
        Long durationMs,
        String profileId,
        String sessionId,
        String island,
        String zone,
        String key,
        Double amount,
        Double coins,
        String source,
        Map<String, String> attributes) {
}
