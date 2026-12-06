package de.vantrex.skysens.backend.event.adapter.out.persistence;

import de.vantrex.skysens.backend.event.application.port.out.EventRepository;
import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes to the {@code event} table: the idempotent insert as native SQL, deletions through JPA. {@code attributes} is
 * stored as JSON text and never looked into by SQL.
 */
@Repository
class EventPersistenceAdapter implements EventRepository {

    // ON CONFLICT DO NOTHING on the primary key (player_uuid, event_id), the ingest's idempotency key: a re-sent event
    // inserts nothing and reports update count 0, which is the duplicate count. JPA has no insert-if-absent (persist
    // throws on a duplicate key and aborts the transaction on PostgreSQL), so this stays native. Safe against
    // concurrent inserts. Run once per row, not as a JDBC batch: the per-row count is the duplicate count, and batched
    // counts can be SUCCESS_NO_INFO.
    private static final String INSERT = "INSERT INTO event (player_uuid, event_id, profile_id, session_id, type, kind, "
            + "occurred_at, received_at, duration_ms, island, zone, event_key, amount, coins, source, attributes, "
            + "schema_version, clock_adjusted) VALUES (:player_uuid, :event_id, :profile_id, :session_id, :type, :kind, "
            + ":occurred_at, :received_at, :duration_ms, :island, :zone, :event_key, :amount, :coins, :source, "
            + ":attributes, :schema_version, :clock_adjusted) ON CONFLICT (player_uuid, event_id) DO NOTHING";

    /** Ids per DELETE of {@link #deleteProfilelessOf}, well below any driver's parameter limit. */
    private static final int DELETE_CHUNK = 500;

    private final EventJpaRepository events;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    EventPersistenceAdapter(EventJpaRepository events, JdbcClient jdbc, JsonMapper json) {
        this.events = events;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public boolean insertIfAbsent(EventRecord event) {
        Map<String, Object> params = new HashMap<>();
        params.put("player_uuid", event.playerUuid());
        params.put("event_id", event.eventId());
        params.put("profile_id", event.profileId());
        params.put("session_id", event.sessionId());
        params.put("type", event.type());
        params.put("kind", event.kind());
        params.put("occurred_at", utc(event.occurredAt()));
        params.put("received_at", utc(event.receivedAt()));
        params.put("duration_ms", event.durationMs());
        params.put("island", event.island());
        params.put("zone", event.zone());
        params.put("event_key", event.key());
        params.put("amount", event.amount());
        params.put("coins", event.coins());
        params.put("source", event.source());
        params.put("attributes", event.attributes() == null ? null : json.writeValueAsString(event.attributes()));
        params.put("schema_version", event.schemaVersion());
        params.put("clock_adjusted", event.clockAdjusted());
        return jdbc.sql(INSERT).params(params).update() > 0;
    }

    @Override
    public int delete(UUID player, ProfileFilter filter) {
        return switch (filter) {
            case ProfileFilter.Any any -> events.deleteByPlayer(player);
            case ProfileFilter.Unknown unknown -> events.deleteByPlayerWithoutProfile(player);
            case ProfileFilter.Id id -> events.deleteByPlayerAndProfile(player, id.profileId());
        };
    }

    /**
     * In a session, an event without a profile belongs to the profile before it, or, at the start of the session, to
     * the first profile that follows (the attribution of the query feature's {@code CoverageCalculator}; typically the
     * {@code session.start} recorded before the profile was known).
     */
    @Override
    public int deleteProfilelessOf(UUID player, UUID profileId) {
        List<UUID> doomed = new ArrayList<>();
        UUID session = null;
        UUID current = null;
        List<UUID> leading = new ArrayList<>();
        for (Object[] row : events.findSessionEventsOfProfile(player, profileId)) {
            UUID eventSession = (UUID) row[0];
            UUID eventId = (UUID) row[1];
            UUID eventProfile = (UUID) row[2];
            if (!eventSession.equals(session)) {
                session = eventSession;
                current = null;
                leading.clear();
            }
            if (eventProfile != null) {
                if (current == null && eventProfile.equals(profileId)) {
                    doomed.addAll(leading);
                }
                leading.clear();
                current = eventProfile;
            } else if (current == null) {
                leading.add(eventId);
            } else if (current.equals(profileId)) {
                doomed.add(eventId);
            }
        }
        int deleted = 0;
        for (int i = 0; i < doomed.size(); i += DELETE_CHUNK) {
            deleted += events.deleteByPlayerAndEventIds(player,
                    doomed.subList(i, Math.min(i + DELETE_CHUNK, doomed.size())));
        }
        return deleted;
    }

    /**
     * Native: JPQL has no {@code LIMIT} in a {@code DELETE}. The types are written as SQL literals (they are valid type
     * names, {@code [a-z0-9_.]}, checked here), so PostgreSQL can match the partial index
     * {@code event_networth_items_time} (V7) also for a generic plan.
     */
    @Override
    public int deleteOlderThan(Collection<String> types, Instant cutoff, int limit) {
        String typeList = types.stream().map(t -> {
            if (!EventValidator.isValidType(t)) {
                throw new IllegalArgumentException("not a valid event type: " + t);
            }
            return "'" + t + "'";
        }).collect(Collectors.joining(", "));
        return jdbc.sql("DELETE FROM event WHERE (player_uuid, event_id) IN (SELECT player_uuid, event_id FROM event "
                        + "WHERE type IN (" + typeList + ") AND occurred_at < :cutoff LIMIT :limit)")
                .param("cutoff", utc(cutoff))
                .param("limit", limit)
                .update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
