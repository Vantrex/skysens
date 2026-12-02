package de.vantrex.skysens.backend.query;

import de.vantrex.skysens.shared.bi.event.EventTypes;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Tracked intervals for {@code GET /stats/coverage} and the {@code trackedMs} of {@code /stats/totals}. SQL selects the
 * sessions that overlap the range and have markers, their markers and (with a profile filter) their profile changes;
 * {@link CoverageCalculator} pairs them in Java, which keeps the SQL portable.
 */
@Service
public class CoverageService {

    private final JdbcClient jdbc;

    public CoverageService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Tracked intervals of the scope's owners, profile and range. The scope's type filter is ignored. */
    public List<CoverageCalculator.Interval> intervals(EventScope scope) {
        Map<String, Object> params = new HashMap<>();
        String sessions = sessionsSql(scope, params);

        Map<String, SessionBuilder> byKey = new LinkedHashMap<>();
        jdbc.sql(sessions + " ORDER BY player_uuid, session_id").params(params).query(rs -> {
            UUID member = rs.getObject("player_uuid", UUID.class);
            UUID session = rs.getObject("session_id", UUID.class);
            byKey.put(key(member, session), new SessionBuilder(member,
                    millis(rs.getObject("first_at", OffsetDateTime.class)),
                    millis(rs.getObject("last_at", OffsetDateTime.class))));
        });
        if (byKey.isEmpty()) {
            return List.of();
        }

        // Ties: an end before a start at the same millisecond ('session.end' < 'session.start'), so BI off/on in
        // the same tick doesn't leave a gap or an orphan start.
        jdbc.sql("SELECT e.player_uuid, e.session_id, e.type, e.occurred_at FROM event e JOIN (" + sessions + ") s "
                        + "ON s.player_uuid = e.player_uuid AND s.session_id = e.session_id "
                        + "WHERE e.type = :m_start OR e.type = :m_end "
                        + "ORDER BY e.player_uuid, e.session_id, e.occurred_at, e.type")
                .params(params)
                .query(rs -> {
                    SessionBuilder builder = byKey.get(key(rs.getObject("player_uuid", UUID.class),
                            rs.getObject("session_id", UUID.class)));
                    if (builder == null) {
                        return; // session committed after the sessions query ran (concurrent upload)
                    }
                    builder.markers.add(new CoverageCalculator.Marker(
                            millis(rs.getObject("occurred_at", OffsetDateTime.class)),
                            EventTypes.SESSION_START.equals(rs.getString("type"))));
                });

        if (!(scope.profile() instanceof ProfileFilter.Any)) {
            // The first event of each session and every event whose profile differs from the one before it.
            jdbc.sql("SELECT player_uuid, session_id, profile_id, occurred_at FROM ("
                            + "SELECT e.player_uuid, e.session_id, e.profile_id, e.occurred_at, e.event_id, "
                            + "LAG(e.profile_id) OVER (PARTITION BY e.player_uuid, e.session_id "
                            + "ORDER BY e.occurred_at, e.event_id) AS prev_profile, "
                            + "ROW_NUMBER() OVER (PARTITION BY e.player_uuid, e.session_id "
                            + "ORDER BY e.occurred_at, e.event_id) AS rn "
                            + "FROM event e JOIN (" + sessions + ") s "
                            + "ON s.player_uuid = e.player_uuid AND s.session_id = e.session_id) t "
                            + "WHERE rn = 1 OR profile_id IS DISTINCT FROM prev_profile "
                            + "ORDER BY player_uuid, session_id, occurred_at, event_id")
                    .params(params)
                    .query(rs -> {
                        SessionBuilder builder = byKey.get(key(rs.getObject("player_uuid", UUID.class),
                                rs.getObject("session_id", UUID.class)));
                        if (builder == null) {
                            return; // session committed after the sessions query ran (concurrent upload)
                        }
                        builder.profileChanges.add(new CoverageCalculator.ProfileChange(
                                millis(rs.getObject("occurred_at", OffsetDateTime.class)),
                                rs.getObject("profile_id", UUID.class)));
                    });
        }

        List<CoverageCalculator.Session> list = new ArrayList<>();
        for (SessionBuilder builder : byKey.values()) {
            list.add(new CoverageCalculator.Session(builder.member, builder.firstAt, builder.lastAt, builder.markers,
                    builder.profileChanges));
        }
        Long from = scope.from() == null ? null : scope.from().toEpochMilli();
        Long to = scope.to() == null ? null : scope.to().toEpochMilli();
        return CoverageCalculator.intervals(list, scope.profile(), from, to);
    }

    /**
     * Sessions of the owners that contain a marker and overlap the range. A session's events (markers included) lie
     * between its first and last event, so it overlaps {@code [from, to)} iff it starts before {@code to} and ends
     * at or after {@code from}.
     */
    private static String sessionsSql(EventScope scope, Map<String, Object> params) {
        params.put("m_owners", scope.owners());
        params.put("m_start", EventTypes.SESSION_START);
        params.put("m_end", EventTypes.SESSION_END);
        StringBuilder sql = new StringBuilder("SELECT player_uuid, session_id, MIN(occurred_at) AS first_at, "
                + "MAX(occurred_at) AS last_at FROM event WHERE player_uuid IN (:m_owners) "
                + "GROUP BY player_uuid, session_id "
                + "HAVING SUM(CASE WHEN type = :m_start OR type = :m_end THEN 1 ELSE 0 END) > 0");
        if (scope.to() != null) {
            sql.append(" AND MIN(occurred_at) < :m_to");
            params.put("m_to", OffsetDateTime.ofInstant(scope.to(), ZoneOffset.UTC));
        }
        if (scope.from() != null) {
            sql.append(" AND MAX(occurred_at) >= :m_from");
            params.put("m_from", OffsetDateTime.ofInstant(scope.from(), ZoneOffset.UTC));
        }
        return sql.toString();
    }

    private static String key(UUID member, UUID session) {
        return member + "/" + session;
    }

    private static long millis(OffsetDateTime time) {
        return time.toInstant().toEpochMilli();
    }

    private static final class SessionBuilder {
        final UUID member;
        final long firstAt;
        final long lastAt;
        final List<CoverageCalculator.Marker> markers = new ArrayList<>();
        final List<CoverageCalculator.ProfileChange> profileChanges = new ArrayList<>();

        SessionBuilder(UUID member, long firstAt, long lastAt) {
            this.member = member;
            this.firstAt = firstAt;
            this.lastAt = lastAt;
        }
    }
}
