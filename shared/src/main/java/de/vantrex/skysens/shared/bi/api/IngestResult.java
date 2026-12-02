package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code POST /api/v1/events}. {@code accepted + duplicates + rejected.size()} equals the number of events
 * sent; the client treats accepted and duplicate events as delivered and drops rejected ones.
 *
 * @param accepted   events stored now
 * @param duplicates events that were already stored (same {@code eventId} for this player)
 * @param rejected   invalid events with the reason, in batch order
 */
public record IngestResult(Integer accepted, Integer duplicates, List<RejectedEvent> rejected) {
}
