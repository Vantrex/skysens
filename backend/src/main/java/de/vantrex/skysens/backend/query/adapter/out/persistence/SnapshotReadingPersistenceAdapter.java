package de.vantrex.skysens.backend.query.adapter.out.persistence;

import de.vantrex.skysens.backend.query.application.port.out.SnapshotReadingRepository;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.SnapshotReading;
import de.vantrex.skysens.backend.query.domain.TimeBuckets;
import de.vantrex.skysens.shared.bi.event.EventKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The newest SNAPSHOT readings of a scope: window functions ({@code ROW_NUMBER() OVER ...}), so native SQL like
 * {@code StatsPersistenceAdapter.latest}. Reads typed columns; {@code attributes} is only returned, never looked into.
 */
@Repository
class SnapshotReadingPersistenceAdapter implements SnapshotReadingRepository {

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {
    };
    /** The UTC slice of {@code occurred_at}, as in {@code StatsPersistenceAdapter}. */
    private static final String SLICE = "FLOOR(CAST(EXTRACT(EPOCH FROM occurred_at) AS DOUBLE PRECISION) / :slice)";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    SnapshotReadingPersistenceAdapter(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public List<SnapshotReading> newest(EventScope scope) {
        Map<String, Object> params = new HashMap<>();
        String filter = filter(scope, params);
        return jdbc.sql("SELECT player_uuid, type, event_key, event_id, amount, coins, occurred_at, attributes FROM ("
                        + "SELECT player_uuid, type, event_key, event_id, amount, coins, occurred_at, attributes, "
                        + "ROW_NUMBER() OVER (PARTITION BY player_uuid, type, event_key "
                        + "ORDER BY occurred_at DESC, event_id DESC) AS rn FROM event WHERE " + filter + ") t "
                        + "WHERE rn = 1")
                .params(params)
                .query((rs, n) -> reading(rs, rs.getString("attributes")))
                .list();
    }

    @Override
    public List<SnapshotReading> newestPerSlice(EventScope scope) {
        Map<String, Object> params = new HashMap<>();
        String filter = filter(scope, params);
        params.put("slice", TimeBuckets.SLICE_SECONDS);
        return jdbc.sql("SELECT player_uuid, type, event_key, event_id, amount, coins, occurred_at FROM ("
                        + "SELECT player_uuid, type, event_key, event_id, amount, coins, occurred_at, ROW_NUMBER() OVER ("
                        + "PARTITION BY player_uuid, type, event_key, slice ORDER BY occurred_at DESC, event_id DESC) "
                        + "AS rn FROM (SELECT player_uuid, type, event_key, event_id, amount, coins, occurred_at, "
                        + SLICE + " AS slice FROM event WHERE " + filter + ") s) t WHERE rn = 1")
                .params(params)
                .query((rs, n) -> reading(rs, null))
                .list();
    }

    /** The scope (ScopeSql, the owner filter) plus SNAPSHOT; fills {@code params}. */
    private static String filter(EventScope scope, Map<String, Object> params) {
        ScopeSql where = ScopeSql.sql(scope);
        params.putAll(where.params());
        params.put("kind", EventKind.SNAPSHOT.name());
        return where.sql() + " AND kind = :kind";
    }

    private SnapshotReading reading(ResultSet rs, String attributes) throws SQLException {
        return new SnapshotReading(
                rs.getObject("player_uuid", UUID.class),
                rs.getString("type"),
                rs.getString("event_key"),
                rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                rs.getObject("event_id", UUID.class),
                rs.getObject("amount", Double.class),
                rs.getObject("coins", Double.class),
                attributes == null ? null : json.readValue(attributes, ATTRIBUTES));
    }
}
