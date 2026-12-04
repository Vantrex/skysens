package de.vantrex.skysens.backend.query.adapter.out.persistence;

import de.vantrex.skysens.backend.query.application.port.out.StatsRepository;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.TimeBuckets;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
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
 * Aggregate queries over {@code event}: grouping and sums only on typed columns, never on {@code attributes}.
 * Sub-selects are used so ORDER BY/GROUP BY only name plain aliases.
 */
@Repository
class StatsPersistenceAdapter implements StatsRepository {

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {
    };
    private static final String SUMS = "COUNT(*) AS cnt, SUM(amount) AS amount_sum, SUM(coins) AS coins_sum, "
            + "SUM(duration_ms) AS duration_sum, SUM(CASE WHEN coins > 0 THEN coins END) AS coins_in, "
            + "SUM(CASE WHEN coins < 0 THEN coins END) AS coins_out";
    /**
     * The UTC slice of {@code occurred_at}. {@code EXTRACT(EPOCH ...)} gives UTC seconds for
     * {@code TIMESTAMP WITH TIME ZONE}; it is cast to DOUBLE PRECISION before dividing because H2's NUMERIC division
     * rounds to the dividend's scale.
     */
    private static final String SLICE = "FLOOR(CAST(EXTRACT(EPOCH FROM occurred_at) AS DOUBLE PRECISION) / :slice)";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    StatsPersistenceAdapter(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public List<StatRow> totals(EventScope scope) {
        ScopeSql where = ScopeSql.of(scope, "");
        return jdbc.sql("SELECT type AS grp, " + SUMS + " FROM event WHERE " + where.sql() + " GROUP BY type ORDER BY type")
                .params(where.params())
                .query((rs, n) -> statRow(rs))
                .list();
    }

    @Override
    public List<StatRow> breakdown(EventScope scope, String type, StatsGroupBy groupBy, int limit) {
        String column = switch (groupBy) {
            case KEY -> "event_key";
            case ISLAND -> "island";
            case SOURCE -> "source";
            case MEMBER -> "player_uuid";
            case SESSION -> "session_id";
        };
        ScopeSql where = ScopeSql.of(scope, "");
        Map<String, Object> params = new HashMap<>(where.params());
        params.put("type", type);
        params.put("limit", limit);
        return jdbc.sql("SELECT grp, cnt, amount_sum, coins_sum, duration_sum, coins_in, coins_out FROM ("
                        + "SELECT " + column + " AS grp, " + SUMS + " FROM event WHERE " + where.sql()
                        + " AND type = :type GROUP BY " + column + ") t "
                        + "ORDER BY coins_sum DESC NULLS LAST, cnt DESC, grp NULLS LAST LIMIT :limit")
                .params(params)
                .query((rs, n) -> statRow(rs))
                .list();
    }

    @Override
    public List<SliceSums> seriesSlices(EventScope scope, String type, String key) {
        Map<String, Object> params = new HashMap<>();
        String filter = typeAndKey(scope, type, key, params);
        return jdbc.sql("SELECT slice, " + SUMS + " FROM (SELECT " + SLICE + " AS slice, amount, coins, duration_ms "
                        + "FROM event WHERE " + filter + ") t GROUP BY slice")
                .params(params)
                .query((rs, n) -> new SliceSums(sliceStart(rs), sums(rs)))
                .list();
    }

    /**
     * The window runs over the slice alias of a sub-select ({@code ROW_NUMBER() OVER (PARTITION BY player, key,
     * slice)}), so it stays plain SQL.
     */
    @Override
    public List<SliceReading> newestReadings(EventScope scope, String type, String key) {
        Map<String, Object> params = new HashMap<>();
        String filter = typeAndKey(scope, type, key, params);
        params.put("kind", EventKind.SNAPSHOT.name());
        return jdbc.sql("SELECT player_uuid, event_key, event_id, slice, amount, occurred_at FROM ("
                        + "SELECT player_uuid, event_key, event_id, slice, amount, occurred_at, ROW_NUMBER() OVER ("
                        + "PARTITION BY player_uuid, event_key, slice ORDER BY occurred_at DESC, event_id DESC) AS rn "
                        + "FROM (SELECT player_uuid, event_key, event_id, amount, occurred_at, " + SLICE + " AS slice "
                        + "FROM event WHERE " + filter + " AND kind = :kind AND amount IS NOT NULL) s) t WHERE rn = 1")
                .params(params)
                .query((rs, n) -> new SliceReading(
                        sliceStart(rs),
                        rs.getObject("player_uuid", UUID.class),
                        rs.getString("event_key"),
                        rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("event_id", UUID.class),
                        rs.getDouble("amount")))
                .list();
    }

    @Override
    public List<Snapshot> latest(EventScope scope, String type, String key) {
        Map<String, Object> params = new HashMap<>();
        String filter = typeAndKey(scope, type, key, params);
        params.put("kind", EventKind.SNAPSHOT.name());
        return jdbc.sql("SELECT player_uuid, event_key, amount, occurred_at, attributes FROM ("
                        + "SELECT player_uuid, event_key, amount, occurred_at, attributes, ROW_NUMBER() OVER ("
                        + "PARTITION BY player_uuid, event_key ORDER BY occurred_at DESC, event_id DESC) AS rn "
                        + "FROM event WHERE " + filter + " AND kind = :kind) t "
                        + "WHERE rn = 1 ORDER BY event_key NULLS FIRST, player_uuid")
                .params(params)
                .query((rs, n) -> {
                    String attributes = rs.getString("attributes");
                    return new Snapshot(
                            rs.getObject("player_uuid", UUID.class),
                            rs.getString("event_key"),
                            rs.getObject("amount", Double.class),
                            rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                            attributes == null ? null : json.readValue(attributes, ATTRIBUTES));
                })
                .list();
    }

    /** The scope plus {@code type = :type} (and {@code event_key = :key}); fills {@code params}. */
    private static String typeAndKey(EventScope scope, String type, String key, Map<String, Object> params) {
        ScopeSql where = ScopeSql.of(scope, "");
        params.putAll(where.params());
        params.put("type", type);
        params.put("slice", TimeBuckets.SLICE_SECONDS);
        String sql = where.sql() + " AND type = :type";
        if (key != null) {
            sql += " AND event_key = :key";
            params.put("key", key);
        }
        return sql;
    }

    private static long sliceStart(ResultSet rs) throws SQLException {
        return number(rs, "slice").longValue() * TimeBuckets.SLICE_SECONDS * 1000;
    }

    private static StatRow statRow(ResultSet rs) throws SQLException {
        Object group = rs.getObject("grp");
        Sums sums = sums(rs);
        return new StatRow(group == null ? null : group.toString(), sums.count(), sums.amount(), sums.coins(),
                sums.durationMs(), sums.coinsIn(), sums.coinsOut());
    }

    private static Sums sums(ResultSet rs) throws SQLException {
        return new Sums(rs.getLong("cnt"), doubleOrNull(rs, "amount_sum"), doubleOrNull(rs, "coins_sum"),
                longOrNull(rs, "duration_sum"), doubleOrNull(rs, "coins_in"), doubleOrNull(rs, "coins_out"));
    }

    // SUM(bigint) is NUMERIC on PostgreSQL and SUM(double) may come back as BigDecimal too, so go through Number.
    private static Number number(ResultSet rs, String column) throws SQLException {
        return (Number) rs.getObject(column);
    }

    private static Double doubleOrNull(ResultSet rs, String column) throws SQLException {
        Number value = number(rs, column);
        return value == null ? null : value.doubleValue();
    }

    private static Long longOrNull(ResultSet rs, String column) throws SQLException {
        Number value = number(rs, column);
        return value == null ? null : value.longValue();
    }
}
