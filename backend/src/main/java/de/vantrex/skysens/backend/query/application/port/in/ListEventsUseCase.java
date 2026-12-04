package de.vantrex.skysens.backend.query.application.port.in;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.query.domain.EventCursor;
import de.vantrex.skysens.shared.bi.api.EventPage;

/** {@code GET /events}: raw events for timelines, newest first, paged by cursor. */
public interface ListEventsUseCase {

    /** One page of at most {@code pageSize} events after {@code after} ({@code null}: the first page). */
    EventPage list(AuthenticatedPlayer caller, ScopeRequest scope, EventCursor after, int pageSize);
}
