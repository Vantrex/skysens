package de.vantrex.skysens.backend.query.application.port.out;

import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.query.domain.EventCursor;
import de.vantrex.skysens.backend.query.domain.EventScope;
import java.util.List;

/** Raw reads of the {@code event} table. */
public interface EventReadRepository {

    /**
     * Events of the scope, newest first ({@code occurred_at}, then player, then event id, all descending), starting
     * after {@code after} (exclusive) if given.
     */
    List<EventRecord> page(EventScope scope, EventCursor after, int limit);
}
