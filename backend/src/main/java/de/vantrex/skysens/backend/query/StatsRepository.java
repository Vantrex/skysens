package de.vantrex.skysens.backend.query;

import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.SeriesPoint;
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

/**
 * Aggregate queries over {@code event}. Portable SQL (H2 in PostgreSQL mode and PostgreSQL): grouping and sums only
 * on typed columns, never on {@code attributes}. Sub-selects are used so ORDER BY/GROUP BY only name plain aliases.
 */
@Repository
public class StatsRepository {

    private static final String SUMS = "COUNT(*) AS cnt, SUM(amount) AS amount_sum, SUM(coins) AS coins_sum, "
            + "SUM(duration_ms) AS duration_sum, SUM(CASE WHEN coins > 0 THEN coins END) AS coins_in, "
            + "SUM(CASE WHEN coins < 0 THEN coins END) AS coins_out";

    /** Shift of the epoch seconds so WEEK buckets start on Monday (1970-01-01 was a Thursday). */
    private static final long WEEK_SHIFT_SECONDS = 3 * 86_400L;

    private final JdbcClient jdbc;

    public StatsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Sums per type, sorted by type. */
    public List<StatRow> totals(EventScope scope) {
        EventScope.Sql where = scope.where("");
        return jdbc.sql("SELECT type AS grp, " + SUMS + " FROM event WHERE " + where.sql() + " GROUP BY type ORDER BY type")
                .params(where.params())
                .query((rs, n) -> statRow(rs))
                .list();
    }

    /** Sums of one type per group, by coins descending (no coins last), then count. */
    public List<StatRow> breakdown(EventScope scope, String type, StatsGroupBy groupBy, int limit) {
        String column = switch (groupBy) {
            case KEY -> "event_key";
            case ISLAND -> "island";
            case SOURCE -> "source";
            case MEMBER -> "player_uuid";
            case SESSION -> "session_id";
        };
        EventScope.Sql where = scope.where("");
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

    /**
     * Sums of one type (and optionally one key) per UTC-aligned bucket. The bucket index is computed from
     * {@code EXTRACT(EPOCH FROM occurred_at)}, which H2 and PostgreSQL both answer in UTC seconds for
     * {@code TIMESTAMP WITH TIME ZONE}, independent of the session time zone. It is cast to DOUBLE PRECISION before
     * dividing: H2's NUMERIC division rounds to the dividend's scale, which would move events in the second half of a
     * bucket into the next one.
     */
    public List<SeriesPoint> series(EventScope scope, String type, String key, SeriesBucket bucket) {
        long size = bucket.millis() / 1000;
        long shift = bucket == SeriesBucket.WEEK ? WEEK_SHIFT_SECONDS : 0;
        EventScope.Sql where = scope.where("");
        Map<String, Object> params = new HashMap<>(where.params());
        params.put("type", type);
        params.put("size", size);
        params.put("shift", shift);
        String keyFilter = "";
        if (key != null) {
            keyFilter = " AND event_key = :key";
            params.put("key", key);
        }
        return jdbc.sql("SELECT bucket, " + SUMS + " FROM ("
                        + "SELECT FLOOR((CAST(EXTRACT(EPOCH FROM occurred_at) AS DOUBLE PRECISION) + :shift) / :size) "
                        + "AS bucket, amount, coins, "
                        + "duration_ms FROM event WHERE " + where.sql() + " AND type = :type" + keyFilter + ") t "
                        + "GROUP BY bucket ORDER BY bucket")
                .params(params)
                .query((rs, n) -> new SeriesPoint(
                        (number(rs, "bucket").longValue() * size - shift) * 1000,
                        rs.getLong("cnt"),
                        doubleOrNull(rs, "amount_sum"),
                        doubleOrNull(rs, "coins_sum"),
                        longOrNull(rs, "duration_sum"),
                        doubleOrNull(rs, "coins_in"),
                        doubleOrNull(rs, "coins_out")))
                .list();
    }

    /** A SNAPSHOT reading. */
    public record Snapshot(UUID member, String key, Double amount, OffsetDateTime occurredAt, String attributes) {
    }

    /** The latest SNAPSHOT of the type per member and key (ties broken by event id), sorted by key then member. */
    public List<Snapshot> latest(EventScope scope, String type, String key) {
        EventScope.Sql where = scope.where("");
        Map<String, Object> params = new HashMap<>(where.params());
        params.put("type", type);
        params.put("kind", EventKind.SNAPSHOT.name());
        String keyFilter = "";
        if (key != null) {
            keyFilter = " AND event_key = :key";
            params.put("key", key);
        }
        return jdbc.sql("SELECT player_uuid, event_key, amount, occurred_at, attributes FROM ("
                        + "SELECT player_uuid, event_key, amount, occurred_at, attributes, ROW_NUMBER() OVER ("
                        + "PARTITION BY player_uuid, event_key ORDER BY occurred_at DESC, event_id DESC) AS rn "
                        + "FROM event WHERE " + where.sql() + " AND type = :type AND kind = :kind" + keyFilter + ") t "
                        + "WHERE rn = 1 ORDER BY event_key NULLS FIRST, player_uuid")
                .params(params)
                .query((rs, n) -> new Snapshot(
                        rs.getObject("player_uuid", UUID.class),
                        rs.getString("event_key"),
                        rs.getObject("amount", Double.class),
                        rs.getObject("occurred_at", OffsetDateTime.class),
                        rs.getString("attributes")))
                .list();
    }

    private static StatRow statRow(ResultSet rs) throws SQLException {
        Object group = rs.getObject("grp");
        return new StatRow(
                group == null ? null : group.toString(),
                rs.getLong("cnt"),
                doubleOrNull(rs, "amount_sum"),
                doubleOrNull(rs, "coins_sum"),
                longOrNull(rs, "duration_sum"),
                doubleOrNull(rs, "coins_in"),
                doubleOrNull(rs, "coins_out"));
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
