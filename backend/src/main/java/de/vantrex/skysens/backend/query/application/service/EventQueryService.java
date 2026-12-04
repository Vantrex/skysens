package de.vantrex.skysens.backend.query.application.service;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.query.application.port.in.ListEventsUseCase;
import de.vantrex.skysens.backend.query.application.port.in.ScopeRequest;
import de.vantrex.skysens.backend.query.application.port.out.EventReadRepository;
import de.vantrex.skysens.backend.query.domain.EventCursor;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.EventPage;
import de.vantrex.skysens.shared.bi.api.StoredEvent;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@code GET /events}: raw events, paged by a keyset cursor. */
@Service
public class EventQueryService implements ListEventsUseCase {

    private final MemberResolver members;
    private final EventReadRepository events;

    EventQueryService(MemberResolver members, EventReadRepository events) {
        this.members = members;
        this.events = events;
    }

    @Override
    @Transactional(readOnly = true)
    public EventPage list(AuthenticatedPlayer caller, ScopeRequest request, EventCursor after, int pageSize) {
        // One extra row tells whether there is a next page.
        List<EventRecord> rows = events.page(members.scope(caller, request), after, pageSize + 1);
        String next = null;
        if (rows.size() > pageSize) {
            rows = rows.subList(0, pageSize);
            EventRecord last = rows.getLast();
            next = new EventCursor(last.occurredAt(), last.playerUuid(), last.eventId()).encode();
        }
        return new EventPage(rows.stream().map(EventQueryService::toStored).toList(), next);
    }

    private static StoredEvent toStored(EventRecord row) {
        EventDto dto = new EventDto(
                row.eventId().toString(),
                row.type(),
                row.kind(),
                row.occurredAt().toEpochMilli(),
                row.durationMs(),
                row.profileId() == null ? null : row.profileId().toString(),
                row.sessionId().toString(),
                row.island(),
                row.zone(),
                row.key(),
                row.amount(),
                row.coins(),
                row.source(),
                row.attributes());
        return new StoredEvent(row.playerUuid().toString(), dto, row.receivedAt().toEpochMilli(), row.clockAdjusted());
    }
}
