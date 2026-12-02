package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Body of {@code POST /api/v1/events}. At most
 * {@link de.vantrex.skysens.shared.bi.event.EventLimits#MAX_BATCH_EVENTS} events and
 * {@link de.vantrex.skysens.shared.bi.event.EventLimits#MAX_BATCH_BYTES} bytes, else 413.
 *
 * @param schemaVersion {@link de.vantrex.skysens.shared.bi.event.EventLimits#SCHEMA_VERSION} of the client
 * @param events        the events; re-sending one that was stored before counts as a duplicate
 */
public record EventBatch(Integer schemaVersion, List<EventDto> events) {
}
