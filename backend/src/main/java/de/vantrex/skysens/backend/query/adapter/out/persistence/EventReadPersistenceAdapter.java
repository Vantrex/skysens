package de.vantrex.skysens.backend.query.adapter.out.persistence;

import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.query.application.port.out.EventReadRepository;
import de.vantrex.skysens.backend.query.domain.EventCursor;
import de.vantrex.skysens.backend.query.domain.EventScope;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Raw, paged reads of the {@code event} table, in JPQL. */
@Repository
class EventReadPersistenceAdapter implements EventReadRepository {

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {
    };

    private final EntityManager em;
    private final JsonMapper json;

    EventReadPersistenceAdapter(EntityManager em, JsonMapper json) {
        this.em = em;
        this.json = json;
    }

    @Override
    public List<EventRecord> page(EventScope scope, EventCursor after, int limit) {
        ScopeSql where = ScopeSql.jpql(scope, "e");
        StringBuilder jpql = new StringBuilder("SELECT e FROM EventView e WHERE ").append(where.sql());
        if (after != null) {
            jpql.append(" AND (e.occurredAt < :c_at OR (e.occurredAt = :c_at AND (e.playerUuid < :c_player"
                    + " OR (e.playerUuid = :c_player AND e.eventId < :c_event))))");
        }
        jpql.append(" ORDER BY e.occurredAt DESC, e.playerUuid DESC, e.eventId DESC");
        TypedQuery<EventView> query = em.createQuery(jpql.toString(), EventView.class).setMaxResults(limit);
        where.params().forEach(query::setParameter);
        if (after != null) {
            query.setParameter("c_at", after.occurredAt());
            query.setParameter("c_player", after.playerUuid());
            query.setParameter("c_event", after.eventId());
        }
        return query.getResultList().stream().map(this::record).toList();
    }

    private EventRecord record(EventView e) {
        return new EventRecord(e.playerUuid, e.eventId, e.profileId, e.sessionId, e.type, e.kind, e.occurredAt,
                e.receivedAt, e.durationMs, e.island, e.zone, e.key, e.amount, e.coins, e.source,
                e.attributes == null ? null : json.readValue(e.attributes, ATTRIBUTES), e.schemaVersion,
                e.clockAdjusted);
    }
}
