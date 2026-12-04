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
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Aggregate queries over {@code event}: grouping and sums only on typed columns, never on {@code attributes}. Totals
 * and breakdown are JPQL on {@link EventView}; the time-bucketed series and the latest snapshots need epoch arithmetic
 * and window functions, so they are native SQL (sub-selects, so ORDER BY/GROUP BY only name plain aliases).
 */
@Repository
class StatsPersistenceAdapter implements StatsRepository {

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {
    };
    private static final String SUMS = "COUNT(*) AS cnt, SUM(amount) AS amount_sum, SUM(coins) AS coins_sum, "
            + "SUM(duration_ms) AS duration_sum, SUM(CASE WHEN coins > 0 THEN coins END) AS coins_in, "
            + "SUM(CASE WHEN coins < 0 THEN coins END) AS coins_out";
    /** The JPQL sums of the totals and the breakdown, in the order {@link #statRow(Object[])} reads them. */
    private static final String JPQL_SUMS = "COUNT(*), SUM(e.amount), SUM(e.coins), SUM(e.durationMs), "
            + "SUM(CASE WHEN e.coins > 0 THEN e.coins END), SUM(CASE WHEN e.coins < 0 THEN e.coins END)";
    /**
     * The UTC slice of {@code occurred_at}. {@code EXTRACT(EPOCH ...)} gives UTC seconds for
     * {@code TIMESTAMP WITH TIME ZONE}, as NUMERIC; dividing it as DOUBLE PRECISION keeps the fraction for FLOOR.
     */
    private static final String SLICE = "FLOOR(CAST(EXTRACT(EPOCH FROM occurred_at) AS DOUBLE PRECISION) / :slice)";

    private final EntityManager em;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    StatsPersistenceAdapter(EntityManager em, JdbcClient jdbc, JsonMapper json) {
        this.em = em;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public List<StatRow> totals(EventScope scope) {
        ScopeSql where = ScopeSql.jpql(scope, "e");
        return statRows(em.createQuery("SELECT e.type, " + JPQL_SUMS + " FROM EventView e WHERE " + where.sql()
                + " GROUP BY e.type ORDER BY e.type", Object[].class), where);
    }

    @Override
    public List<StatRow> breakdown(EventScope scope, String type, StatsGroupBy groupBy, int limit) {
        String group = switch (groupBy) {
            case KEY -> "e.key";
            case ISLAND -> "e.island";
            case SOURCE -> "e.source";
            case MEMBER -> "e.playerUuid";
            case SESSION -> "e.sessionId";
        };
        ScopeSql where = ScopeSql.jpql(scope, "e");
        TypedQuery<Object[]> query = em.createQuery("SELECT " + group + ", " + JPQL_SUMS + " FROM EventView e WHERE "
                + where.sql() + " AND e.type = :type GROUP BY " + group
                + " ORDER BY SUM(e.coins) DESC NULLS LAST, COUNT(*) DESC, " + group + " NULLS LAST", Object[].class)
                .setParameter("type", type)
                .setMaxResults(limit);
        return statRows(query, where);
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
        ScopeSql where = ScopeSql.sql(scope);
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

    private static List<StatRow> statRows(TypedQuery<Object[]> query, ScopeSql where) {
        where.params().forEach(query::setParameter);
        return query.getResultList().stream().map(StatsPersistenceAdapter::statRow).toList();
    }

    /** {@code [group, count, amount, coins, duration, coinsIn, coinsOut]} of {@link #JPQL_SUMS}. */
    private static StatRow statRow(Object[] row) {
        return new StatRow(row[0] == null ? null : row[0].toString(), ((Number) row[1]).longValue(),
                doubleOrNull(row[2]), doubleOrNull(row[3]), row[4] == null ? null : ((Number) row[4]).longValue(),
                doubleOrNull(row[5]), doubleOrNull(row[6]));
    }

    private static Double doubleOrNull(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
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
