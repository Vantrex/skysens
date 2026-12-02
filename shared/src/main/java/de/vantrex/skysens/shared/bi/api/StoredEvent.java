package de.vantrex.skysens.shared.bi.api;

/**
 * An event as stored by the backend ({@code GET /events}).
 *
 * @param member        UUID of the player who recorded it
 * @param event         the event; {@code occurredAt} is the receive time if {@code clockAdjusted}
 * @param receivedAt    epoch millis when the backend stored it
 * @param clockAdjusted whether {@code occurredAt} was more than 10 minutes in the future and was clamped
 */
public record StoredEvent(String member, EventDto event, Long receivedAt, Boolean clockAdjusted) {
}
