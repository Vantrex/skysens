package de.vantrex.skysens.backend.query.application.port.in;

import de.vantrex.skysens.backend.query.domain.EventCursor;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.shared.bi.api.EventPage;

/** {@code GET /events}: raw events for timelines, newest first, paged by cursor. */
public interface ListEventsUseCase {

    /**
     * One page of at most {@code pageSize} events after {@code after} ({@code null}: the first page). The scope comes
     * from {@link ResolveScopeUseCase}, which made the access decision.
     */
    EventPage list(EventScope scope, EventCursor after, int pageSize);
}
