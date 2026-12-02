package de.vantrex.skysens.backend.event;

import de.vantrex.skysens.backend.query.EventScope;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The {@code event} table: idempotent insert, paged reads, deletion. Plain SQL that runs on H2 (PostgreSQL mode) and
 * PostgreSQL; {@code attributes} is stored as JSON text and never looked into by SQL.
 */
@Repository
public class EventRepository {

    private static final String COLUMNS = "player_uuid, event_id, profile_id, session_id, type, kind, occurred_at, "
            + "received_at, duration_ms, island, zone, event_key, amount, coins, source, attributes, schema_version, "
            + "clock_adjusted";

    // ON CONFLICT DO NOTHING *without* a conflict target: H2 2.5 (MODE=PostgreSQL) parses only this form and returns
    // update count 1/0 like PostgreSQL (proven in EventRepositoryTest). The primary key is the table's only unique
    // constraint, so it means "(player_uuid, event_id) exists". Unlike MERGE it is safe against concurrent inserts on
    // PostgreSQL. Run once per row, not as a JDBC batch: the per-row count is the duplicate count, and batched counts
    // can be SUCCESS_NO_INFO on PostgreSQL.
    private static final String INSERT = "INSERT INTO event (" + COLUMNS + ") VALUES (:player_uuid, :event_id, "
            + ":profile_id, :session_id, :type, :kind, :occurred_at, :received_at, :duration_ms, :island, :zone, "
            + ":event_key, :amount, :coins, :source, :attributes, :schema_version, :clock_adjusted) "
            + "ON CONFLICT DO NOTHING";

    private final JdbcClient jdbc;

    public EventRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A row of the {@code event} table. {@code attributes} is the JSON text or {@code null}. */
    public record EventRow(UUID playerUuid, UUID eventId, UUID profileId, UUID sessionId, String type, String kind,
            Instant occurredAt, Instant receivedAt, Long durationMs, String island, String zone, String key,
            Double amount, Double coins, String source, String attributes, int schemaVersion, boolean clockAdjusted) {
    }

    /** Inserts the row unless {@code (player_uuid, event_id)} exists. Returns whether it was inserted. */
    public boolean insertIfAbsent(EventRow row) {
        Map<String, Object> params = new HashMap<>();
        params.put("player_uuid", row.playerUuid());
        params.put("event_id", row.eventId());
        params.put("profile_id", row.profileId());
        params.put("session_id", row.sessionId());
        params.put("type", row.type());
        params.put("kind", row.kind());
        params.put("occurred_at", utc(row.occurredAt()));
        params.put("received_at", utc(row.receivedAt()));
        params.put("duration_ms", row.durationMs());
        params.put("island", row.island());
        params.put("zone", row.zone());
        params.put("event_key", row.key());
        params.put("amount", row.amount());
        params.put("coins", row.coins());
        params.put("source", row.source());
        params.put("attributes", row.attributes());
        params.put("schema_version", row.schemaVersion());
        params.put("clock_adjusted", row.clockAdjusted());
        return jdbc.sql(INSERT).params(params).update() > 0;
    }

    /**
     * Events of the scope, newest first ({@code occurred_at}, then player, then event id, all descending), starting
     * after {@code after} (exclusive) if given.
     */
    public List<EventRow> page(EventScope scope, EventCursor after, int limit) {
        EventScope.Sql where = scope.where("");
        StringBuilder sql = new StringBuilder("SELECT ").append(COLUMNS).append(" FROM event WHERE ").append(where.sql());
        Map<String, Object> params = new HashMap<>(where.params());
        if (after != null) {
            sql.append(" AND (occurred_at < :c_at OR (occurred_at = :c_at AND (player_uuid < :c_player"
                    + " OR (player_uuid = :c_player AND event_id < :c_event))))");
            params.put("c_at", utc(after.occurredAt()));
            params.put("c_player", after.playerUuid());
            params.put("c_event", after.eventId());
        }
        sql.append(" ORDER BY occurred_at DESC, player_uuid DESC, event_id DESC LIMIT :limit");
        params.put("limit", limit);
        return jdbc.sql(sql.toString()).params(params).query((rs, n) -> new EventRow(
                rs.getObject("player_uuid", UUID.class),
                rs.getObject("event_id", UUID.class),
                rs.getObject("profile_id", UUID.class),
                rs.getObject("session_id", UUID.class),
                rs.getString("type"),
                rs.getString("kind"),
                rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                rs.getObject("received_at", OffsetDateTime.class).toInstant(),
                rs.getObject("duration_ms", Long.class),
                rs.getString("island"),
                rs.getString("zone"),
                rs.getString("event_key"),
                rs.getObject("amount", Double.class),
                rs.getObject("coins", Double.class),
                rs.getString("source"),
                rs.getString("attributes"),
                rs.getInt("schema_version"),
                rs.getBoolean("clock_adjusted"))).list();
    }

    /** Deletes the player's events, all of them or only those of the scope's profile filter. Returns the count. */
    public int delete(EventScope scope) {
        EventScope.Sql where = scope.where("");
        return jdbc.sql("DELETE FROM event WHERE " + where.sql()).params(where.params()).update();
    }

    static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
