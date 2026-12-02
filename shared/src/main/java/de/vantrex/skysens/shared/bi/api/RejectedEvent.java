package de.vantrex.skysens.shared.bi.api;

/**
 * An event of a batch that was not stored.
 *
 * @param eventId the event's id as sent (may be {@code null} or malformed if that is the reason)
 * @param index   position of the event in {@link EventBatch#events()}, so events without a usable id can be matched
 * @param reason  a {@link de.vantrex.skysens.shared.bi.event.RejectReasons} code
 */
public record RejectedEvent(String eventId, Integer index, String reason) {
}
