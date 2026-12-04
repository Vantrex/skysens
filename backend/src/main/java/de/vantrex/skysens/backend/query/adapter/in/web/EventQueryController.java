package de.vantrex.skysens.backend.query.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.backend.query.application.port.in.ListEventsUseCase;
import de.vantrex.skysens.backend.query.application.port.in.ResolveScopeUseCase;
import de.vantrex.skysens.backend.query.domain.EventCursor;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.EventPage;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/events}: raw events for timelines, paged. {@code POST} (ingest) is the event feature's. */
@RestController
public class EventQueryController {

    private final ResolveScopeUseCase scopes;
    private final ListEventsUseCase events;

    EventQueryController(ResolveScopeUseCase scopes, ListEventsUseCase events) {
        this.scopes = scopes;
        this.events = events;
    }

    @GetMapping(ApiPaths.EVENTS)
    public EventPage list(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.TYPES, required = false) String types,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.LIMIT, required = false) String limit,
            @RequestParam(name = QueryParams.CURSOR, required = false) String cursor,
            @RequestParam(name = QueryParams.ATTR, required = false) String attr) {
        // The access decision (403) comes before the limit and cursor checks (400), as it always did.
        EventScope scope = scopes.scope(player, ScopeParams.parse(profile, from, to, types, member, attr));
        int pageSize = Params.limit(limit, EventLimits.DEFAULT_EVENTS_PAGE, EventLimits.MAX_EVENTS_PAGE);
        return events.list(scope, EventCursor.decode(cursor), pageSize);
    }
}
