package de.vantrex.skysens.shared.bi.api;

/**
 * An event as stored by the backend ({@code GET /events}).
 *
 * @param member        UUID of the player who recorded it
 * @param event         the event; if {@code clockAdjusted}, {@code occurredAt} was moved back so that the newest
 *                      event of its batch is at the receive time
 * @param receivedAt    epoch millis when the backend stored it
 * @param clockAdjusted whether {@code occurredAt} was more than 10 minutes in the future and was moved back
 */
public record StoredEvent(String member, EventDto event, Long receivedAt, Boolean clockAdjusted) {
}
