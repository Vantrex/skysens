package de.vantrex.skysens.backend.event.adapter.out.persistence;

import de.vantrex.skysens.backend.event.application.port.out.EventRepository;
import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes to the {@code event} table: idempotent insert and deletion. {@code attributes} is stored as JSON text and
 * never looked into by SQL.
 */
@Repository
class EventPersistenceAdapter implements EventRepository {

    private static final String COLUMNS = "player_uuid, event_id, profile_id, session_id, type, kind, occurred_at, "
            + "received_at, duration_ms, island, zone, event_key, amount, coins, source, attributes, schema_version, "
            + "clock_adjusted";

    // ON CONFLICT DO NOTHING *without* a conflict target: H2 2.5 (MODE=PostgreSQL) parses only this form and returns
    // update count 1/0 like PostgreSQL. The primary key is the table's only unique constraint, so it means
    // "(player_uuid, event_id) exists". Unlike MERGE it is safe against concurrent inserts on PostgreSQL. Run once per
    // row, not as a JDBC batch: the per-row count is the duplicate count, and batched counts can be SUCCESS_NO_INFO.
    private static final String INSERT = "INSERT INTO event (" + COLUMNS + ") VALUES (:player_uuid, :event_id, "
            + ":profile_id, :session_id, :type, :kind, :occurred_at, :received_at, :duration_ms, :island, :zone, "
            + ":event_key, :amount, :coins, :source, :attributes, :schema_version, :clock_adjusted) "
            + "ON CONFLICT DO NOTHING";

    /** Ids per DELETE of {@link #deleteProfilelessOf}, well below any driver's parameter limit. */
    private static final int DELETE_CHUNK = 500;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    EventPersistenceAdapter(JdbcClient jdbc, JsonMapper json) {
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
            case ProfileFilter.Any any -> jdbc.sql("DELETE FROM event WHERE player_uuid = :player")
                    .param("player", player)
                    .update();
            case ProfileFilter.Unknown unknown ->
                    jdbc.sql("DELETE FROM event WHERE player_uuid = :player AND profile_id IS NULL")
                            .param("player", player)
                            .update();
            case ProfileFilter.Id id ->
                    jdbc.sql("DELETE FROM event WHERE player_uuid = :player AND profile_id = :profile")
                            .param("player", player)
                            .param("profile", id.profileId())
                            .update();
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
        // Per session, in the order of the walk below.
        UUID[] session = new UUID[1];
        UUID[] current = new UUID[1];
        List<UUID> leading = new ArrayList<>();
        jdbc.sql("SELECT session_id, event_id, profile_id FROM event WHERE player_uuid = :player AND session_id IN ("
                        + "SELECT session_id FROM event WHERE player_uuid = :player AND profile_id = :profile) "
                        + "ORDER BY session_id, occurred_at, event_id")
                .param("player", player)
                .param("profile", profileId)
                .query(rs -> {
                    UUID sessionId = rs.getObject("session_id", UUID.class);
                    if (!sessionId.equals(session[0])) {
                        session[0] = sessionId;
                        current[0] = null;
                        leading.clear();
                    }
                    UUID profile = rs.getObject("profile_id", UUID.class);
                    if (profile != null) {
                        if (current[0] == null && profile.equals(profileId)) {
                            doomed.addAll(leading);
                        }
                        leading.clear();
                        current[0] = profile;
                    } else if (current[0] == null) {
                        leading.add(rs.getObject("event_id", UUID.class));
                    } else if (current[0].equals(profileId)) {
                        doomed.add(rs.getObject("event_id", UUID.class));
                    }
                });
        int deleted = 0;
        for (int i = 0; i < doomed.size(); i += DELETE_CHUNK) {
            deleted += jdbc.sql("DELETE FROM event WHERE player_uuid = :player AND event_id IN (:ids)")
                    .param("player", player)
                    .param("ids", doomed.subList(i, Math.min(i + DELETE_CHUNK, doomed.size())))
                    .update();
        }
        return deleted;
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
