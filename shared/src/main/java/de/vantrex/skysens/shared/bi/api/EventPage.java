package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * One page of {@code GET /events}, newest first.
 *
 * @param events     the events
 * @param nextCursor pass as {@link QueryParams#CURSOR} for the next (older) page; {@code null} on the last page
 */
public record EventPage(List<StoredEvent> events, String nextCursor) {
}
