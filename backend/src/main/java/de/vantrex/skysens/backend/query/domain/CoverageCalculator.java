package de.vantrex.skysens.backend.query.domain;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Derives tracked intervals from session markers (see {@code docs/architecture/bi.md#tracked-and-not-tracked-periods}).
 * Pure, so the edge cases are unit-tested without a database. Times are epoch millis.
 *
 * <p>Per game session ({@code session_id}), markers are paired in time order, ignoring their profile (a
 * {@code session.start} on joining SkyBlock is usually recorded before the profile is known):
 * <ul>
 *   <li>{@code start} opens an interval; a second {@code start} while one is open is ignored.</li>
 *   <li>{@code end} closes the open interval. An {@code end} with nothing open (its {@code start} was lost, e.g. a
 *       dropped queue segment) covers the session from its first event, but only if it is the session's first
 *       interval; otherwise it is ignored.</li>
 *   <li>An interval still open at the end of the session (crash, lost {@code end}) ends at the session's last event.</li>
 *   <li>A session without any marker is not tracked (e.g. the legacy import).</li>
 * </ul>
 * For a profile filter the intervals are then cut to the parts of the session that belong to the profile: the
 * session's events are split into runs of the same profile; an event without a profile belongs to the profile before
 * it, or, at the start of the session, to the first profile that follows. A session that never knows its profile
 * belongs to {@link ProfileFilter.Unknown}. Finally intervals are clipped to the range and merged per member.
 */
public final class CoverageCalculator {

    private CoverageCalculator() {
    }

    /** A session marker. */
    public record Marker(long at, boolean start) {
    }

    /** An event where the profile of a session changes (or its first event); {@code profileId} may be null. */
    public record ProfileChange(long at, UUID profileId) {
    }

    /**
     * One recorded game session of a member.
     *
     * @param firstAt        time of its first event
     * @param lastAt         time of its last event
     * @param markers        its {@code session.start}/{@code session.end} markers in time order
     * @param profileChanges its profile changes in time order (first event included); only needed with a profile filter
     */
    public record Session(UUID member, long firstAt, long lastAt, List<Marker> markers, List<ProfileChange> profileChanges) {
    }

    /** A tracked interval {@code [from, to)} of a member. */
    public record Interval(UUID member, long from, long to) {

        public long length() {
            return to - from;
        }
    }

    /**
     * The tracked intervals of the sessions, cut to the profile filter and clipped to {@code [from, to)}
     * ({@code null} = unbounded), merged per member, sorted by member then start.
     */
    public static List<Interval> intervals(List<Session> sessions, ProfileFilter profile, Long from, Long to) {
        long lower = from == null ? Long.MIN_VALUE : from;
        long upper = to == null ? Long.MAX_VALUE : to;
        Map<UUID, List<long[]>> byMember = new TreeMap<>();
        for (Session session : sessions) {
            List<long[]> pieces = sessionIntervals(session);
            if (!(profile instanceof ProfileFilter.Any)) {
                pieces = intersect(pieces, profileRuns(session.profileChanges(), profile));
            }
            for (long[] piece : pieces) {
                long start = Math.max(piece[0], lower);
                long end = Math.min(piece[1], upper);
                if (start < end) {
                    byMember.computeIfAbsent(session.member(), k -> new ArrayList<>()).add(new long[] {start, end});
                }
            }
        }
        List<Interval> result = new ArrayList<>();
        byMember.forEach((member, pieces) -> {
            pieces.sort(Comparator.comparingLong(p -> p[0]));
            long[] current = null;
            for (long[] piece : pieces) {
                if (current != null && piece[0] <= current[1]) {
                    current[1] = Math.max(current[1], piece[1]);
                    continue;
                }
                if (current != null) {
                    result.add(new Interval(member, current[0], current[1]));
                }
                current = piece.clone();
            }
            if (current != null) {
                result.add(new Interval(member, current[0], current[1]));
            }
        });
        return result;
    }

    /** Sum of the interval lengths. */
    public static long totalMs(List<Interval> intervals) {
        return intervals.stream().mapToLong(Interval::length).sum();
    }

    static List<long[]> sessionIntervals(Session session) {
        List<long[]> result = new ArrayList<>();
        Long open = null;
        for (Marker marker : session.markers()) {
            if (marker.start()) {
                if (open == null) {
                    open = marker.at();
                }
            } else if (open != null) {
                result.add(new long[] {open, marker.at()});
                open = null;
            } else if (result.isEmpty()) {
                result.add(new long[] {session.firstAt(), marker.at()});
            }
        }
        if (open != null) {
            result.add(new long[] {open, Math.max(open, session.lastAt())});
        }
        return result;
    }

    /** The time ranges of the session that belong to the filtered profile. */
    static List<long[]> profileRuns(List<ProfileChange> changes, ProfileFilter profile) {
        int n = changes.size();
        UUID[] effective = new UUID[n];
        UUID last = null;
        for (int i = 0; i < n; i++) {
            UUID id = changes.get(i).profileId();
            last = id != null ? id : last;
            effective[i] = last;
        }
        // Leading events without a profile belong to the first profile that follows.
        // effective[i] is null only before the first known profile.
        UUID next = null;
        for (int i = 0; i < n; i++) {
            if (effective[i] != null) {
                next = effective[i];
                break;
            }
        }
        for (int i = 0; i < n && effective[i] == null; i++) {
            effective[i] = next;
        }
        List<long[]> runs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!matches(effective[i], profile)) {
                continue;
            }
            long start = i == 0 ? Long.MIN_VALUE : changes.get(i).at();
            long end = i == n - 1 ? Long.MAX_VALUE : changes.get(i + 1).at();
            if (!runs.isEmpty() && runs.getLast()[1] == start) {
                runs.getLast()[1] = end;
            } else {
                runs.add(new long[] {start, end});
            }
        }
        return runs;
    }

    private static boolean matches(UUID effective, ProfileFilter profile) {
        return switch (profile) {
            case ProfileFilter.Any any -> true;
            case ProfileFilter.Unknown unknown -> effective == null;
            case ProfileFilter.Id id -> Objects.equals(effective, id.profileId());
        };
    }

    private static List<long[]> intersect(List<long[]> a, List<long[]> b) {
        List<long[]> result = new ArrayList<>();
        for (long[] x : a) {
            for (long[] y : b) {
                long start = Math.max(x[0], y[0]);
                long end = Math.min(x[1], y[1]);
                if (start < end) {
                    result.add(new long[] {start, end});
                }
            }
        }
        return result;
    }
}
