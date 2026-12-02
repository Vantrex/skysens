package de.vantrex.skysens.backend.query;

import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.SeriesPoint;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import de.vantrex.skysens.shared.bi.event.EventKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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

    /** SQL groups series by UTC slices of this size; every zone offset and DST change is a multiple of it. */
    static final long SLICE_SECONDS = 15 * 60L;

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
     * Sums of one type (and optionally one key) per bucket aligned in {@code zone} (local hours, local midnight,
     * Monday 00:00 local; DST included).
     *
     * <p>SQL only groups by 15-minute UTC slices; the slices are rolled up into local buckets here. Every time zone
     * offset and DST change is a whole multiple of 15 minutes, so a slice never straddles a local bucket boundary, and
     * no time zone arithmetic has to be portable SQL. The slice index comes from {@code EXTRACT(EPOCH FROM ...)}, which
     * H2 and PostgreSQL both answer in UTC seconds for {@code TIMESTAMP WITH TIME ZONE}; it is cast to DOUBLE PRECISION
     * before dividing because H2's NUMERIC division rounds to the dividend's scale.
     */
    public List<SeriesPoint> series(EventScope scope, String type, String key, SeriesBucket bucket, ZoneId zone,
            boolean withLast) {
        EventScope.Sql where = scope.where("");
        Map<String, Object> params = new HashMap<>(where.params());
        params.put("type", type);
        params.put("slice", SLICE_SECONDS);
        String keyFilter = "";
        if (key != null) {
            keyFilter = " AND event_key = :key";
            params.put("key", key);
        }
        TreeMap<Long, SeriesPoint> buckets = new TreeMap<>();
        jdbc.sql("SELECT slice, " + SUMS + " FROM ("
                        + "SELECT FLOOR(CAST(EXTRACT(EPOCH FROM occurred_at) AS DOUBLE PRECISION) / :slice) AS slice, "
                        + "amount, coins, duration_ms FROM event WHERE " + where.sql() + " AND type = :type" + keyFilter
                        + ") t GROUP BY slice")
                .params(params)
                .query(rs -> {
                    long sliceStart = number(rs, "slice").longValue() * SLICE_SECONDS * 1000;
                    long bucketStart = bucketStart(Instant.ofEpochMilli(sliceStart), bucket, zone);
                    SeriesPoint point = new SeriesPoint(bucketStart, rs.getLong("cnt"), doubleOrNull(rs, "amount_sum"),
                            doubleOrNull(rs, "coins_sum"), longOrNull(rs, "duration_sum"), doubleOrNull(rs, "coins_in"),
                            doubleOrNull(rs, "coins_out"));
                    buckets.merge(bucketStart, point, StatsRepository::add);
                });
        if (withLast) {
            Map<Long, Double> last = lastSnapshots(where, params, keyFilter, bucket, zone);
            last.forEach((bucketStart, amount) -> buckets.computeIfPresent(bucketStart, (k, p) -> new SeriesPoint(
                    p.bucketStart(), p.count(), p.amount(), p.coins(), p.durationMs(), p.coinsIn(), p.coinsOut(),
                    amount)));
        }
        return List.copyOf(buckets.values());
    }

    /** The newest reading of one member and key in a bucket. */
    private record Reading(OffsetDateTime at, UUID eventId, double amount) {
        boolean newerThan(Reading other) {
            int byTime = at.compareTo(other.at);
            return byTime != 0 ? byTime > 0 : eventId.compareTo(other.eventId) > 0;
        }
    }

    /**
     * Per local bucket: the amount of the newest SNAPSHOT of every member and key with a reading in the bucket, summed.
     * SQL picks the newest reading per member, key and 15-minute slice (the window runs over the slice alias of a
     * sub-select, so it stays portable); the slices are rolled up here like the sums.
     */
    private Map<Long, Double> lastSnapshots(EventScope.Sql where, Map<String, Object> params, String keyFilter,
            SeriesBucket bucket, ZoneId zone) {
        Map<String, Object> withKind = new HashMap<>(params);
        withKind.put("kind", EventKind.SNAPSHOT.name());
        Map<Long, Map<String, Reading>> newest = new TreeMap<>();
        jdbc.sql("SELECT player_uuid, event_key, event_id, slice, amount, occurred_at FROM ("
                        + "SELECT player_uuid, event_key, event_id, slice, amount, occurred_at, ROW_NUMBER() OVER ("
                        + "PARTITION BY player_uuid, event_key, slice ORDER BY occurred_at DESC, event_id DESC) AS rn "
                        + "FROM (SELECT player_uuid, event_key, event_id, amount, occurred_at, "
                        + "FLOOR(CAST(EXTRACT(EPOCH FROM occurred_at) AS DOUBLE PRECISION) / :slice) AS slice "
                        + "FROM event WHERE " + where.sql() + " AND type = :type AND kind = :kind"
                        + " AND amount IS NOT NULL" + keyFilter + ") s) t WHERE rn = 1")
                .params(withKind)
                .query(rs -> {
                    long sliceStart = number(rs, "slice").longValue() * SLICE_SECONDS * 1000;
                    long bucketStart = bucketStart(Instant.ofEpochMilli(sliceStart), bucket, zone);
                    String member = rs.getObject("player_uuid", UUID.class) + "|" + rs.getString("event_key");
                    Reading reading = new Reading(rs.getObject("occurred_at", OffsetDateTime.class),
                            rs.getObject("event_id", UUID.class), rs.getDouble("amount"));
                    newest.computeIfAbsent(bucketStart, k -> new HashMap<>())
                            .merge(member, reading, (a, b) -> b.newerThan(a) ? b : a);
                });
        Map<Long, Double> out = new HashMap<>();
        newest.forEach((bucketStart, readings) -> out.put(bucketStart,
                readings.values().stream().mapToDouble(Reading::amount).sum()));
        return out;
    }

    /** Start of the local bucket containing {@code instant}, in epoch millis. */
    static long bucketStart(Instant instant, SeriesBucket bucket, ZoneId zone) {
        ZonedDateTime local = instant.atZone(zone);
        return switch (bucket) {
            // Keeps the offset, so the repeated hour of a DST fall-back stays two buckets.
            case HOUR -> local.truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli();
            case DAY -> local.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli();
            case WEEK -> local.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .atStartOfDay(zone).toInstant().toEpochMilli();
        };
    }

    private static SeriesPoint add(SeriesPoint a, SeriesPoint b) {
        return new SeriesPoint(a.bucketStart(), a.count() + b.count(), sum(a.amount(), b.amount()),
                sum(a.coins(), b.coins()), sum(a.durationMs(), b.durationMs()), sum(a.coinsIn(), b.coinsIn()),
                sum(a.coinsOut(), b.coinsOut()), null);
    }

    private static Double sum(Double a, Double b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a + b;
    }

    private static Long sum(Long a, Long b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a + b;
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
