package de.vantrex.skysens.backend.query.application.service;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.query.application.port.in.ScopeRequest;
import de.vantrex.skysens.backend.query.application.port.in.StatsQueryUseCase;
import de.vantrex.skysens.backend.query.application.port.out.CoverageRepository;
import de.vantrex.skysens.backend.query.application.port.out.StatsRepository;
import de.vantrex.skysens.backend.query.domain.CoverageCalculator;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.TimeBuckets;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoverageResponse;
import de.vantrex.skysens.shared.bi.api.LatestResponse;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.SeriesPoint;
import de.vantrex.skysens.shared.bi.api.SeriesResponse;
import de.vantrex.skysens.shared.bi.api.SnapshotDto;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import de.vantrex.skysens.shared.bi.api.TotalsResponse;
import de.vantrex.skysens.shared.bi.api.TrackedInterval;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The aggregate endpoints. Each request's reads run in one read-only transaction, so totals and their tracked time see
 * the same data.
 */
@Service
@Transactional(readOnly = true)
public class StatsService implements StatsQueryUseCase {

    private final MemberResolver members;
    private final StatsRepository stats;
    private final CoverageRepository coverage;

    StatsService(MemberResolver members, StatsRepository stats, CoverageRepository coverage) {
        this.members = members;
        this.stats = stats;
        this.coverage = coverage;
    }

    @Override
    public TotalsResponse totals(AuthenticatedPlayer caller, ScopeRequest request) {
        EventScope scope = members.scope(caller, request);
        long trackedMs = CoverageCalculator.totalMs(intervals(scope));
        return new TotalsResponse(millis(scope.from()), millis(scope.to()), trackedMs, stats.totals(scope));
    }

    @Override
    public BreakdownResponse breakdown(AuthenticatedPlayer caller, ScopeRequest request, String type,
            StatsGroupBy groupBy, int limit) {
        EventScope scope = members.scope(caller, request);
        return new BreakdownResponse(type, groupBy.name(), stats.breakdown(scope, type, groupBy, limit));
    }

    /**
     * The slices are rolled up into local buckets here. With {@code withLast} each point also has {@code last}: per
     * member and key the newest SNAPSHOT amount in the bucket, summed (purse at the end of the bucket; co-op total =
     * sum of the members' purses).
     */
    @Override
    public SeriesResponse series(AuthenticatedPlayer caller, ScopeRequest request, String type, String key,
            SeriesBucket bucket, ZoneId zone, boolean withLast) {
        EventScope scope = members.scope(caller, request);
        TreeMap<Long, SeriesPoint> buckets = new TreeMap<>();
        for (StatsRepository.SliceSums slice : stats.seriesSlices(scope, type, key)) {
            long bucketStart = TimeBuckets.bucketStart(Instant.ofEpochMilli(slice.sliceStart()), bucket, zone);
            StatsRepository.Sums s = slice.sums();
            SeriesPoint point = new SeriesPoint(bucketStart, s.count(), s.amount(), s.coins(), s.durationMs(),
                    s.coinsIn(), s.coinsOut());
            buckets.merge(bucketStart, point, StatsService::add);
        }
        if (withLast) {
            lastPerBucket(scope, type, key, bucket, zone).forEach((bucketStart, amount) ->
                    buckets.computeIfPresent(bucketStart, (k, p) -> new SeriesPoint(p.bucketStart(), p.count(),
                            p.amount(), p.coins(), p.durationMs(), p.coinsIn(), p.coinsOut(), amount)));
        }
        return new SeriesResponse(type, key, bucket.name(), List.copyOf(buckets.values()), zone.getId());
    }

    /** Per local bucket: the newest reading of every member and key in it, summed. */
    private Map<Long, Double> lastPerBucket(EventScope scope, String type, String key, SeriesBucket bucket,
            ZoneId zone) {
        Map<Long, Map<String, StatsRepository.SliceReading>> newest = new TreeMap<>();
        for (StatsRepository.SliceReading reading : stats.newestReadings(scope, type, key)) {
            long bucketStart = TimeBuckets.bucketStart(Instant.ofEpochMilli(reading.sliceStart()), bucket, zone);
            newest.computeIfAbsent(bucketStart, k -> new HashMap<>())
                    .merge(reading.member() + "|" + reading.key(), reading, (a, b) -> newerThan(b, a) ? b : a);
        }
        Map<Long, Double> out = new HashMap<>();
        newest.forEach((bucketStart, readings) -> out.put(bucketStart,
                readings.values().stream().mapToDouble(StatsRepository.SliceReading::amount).sum()));
        return out;
    }

    private static boolean newerThan(StatsRepository.SliceReading a, StatsRepository.SliceReading b) {
        int byTime = a.at().compareTo(b.at());
        return byTime != 0 ? byTime > 0 : a.eventId().compareTo(b.eventId()) > 0;
    }

    @Override
    public LatestResponse latest(AuthenticatedPlayer caller, ScopeRequest request, String type, String key) {
        EventScope scope = members.scope(caller, request);
        List<SnapshotDto> snapshots = stats.latest(scope, type, key).stream()
                .map(s -> new SnapshotDto(s.member().toString(), s.key(), s.amount(), s.occurredAt().toEpochMilli(),
                        s.attributes()))
                .toList();
        return new LatestResponse(type, snapshots);
    }

    @Override
    public CoverageResponse coverage(AuthenticatedPlayer caller, ScopeRequest request) {
        List<CoverageCalculator.Interval> intervals = intervals(members.scope(caller, request));
        return new CoverageResponse(
                intervals.stream().map(i -> new TrackedInterval(i.from(), i.to(), i.member().toString())).toList(),
                CoverageCalculator.totalMs(intervals));
    }

    /** Tracked intervals of the scope's owners, profile and range. The scope's type filter is ignored. */
    private List<CoverageCalculator.Interval> intervals(EventScope scope) {
        List<CoverageCalculator.Session> sessions = coverage.sessions(scope);
        if (sessions.isEmpty()) {
            return List.of();
        }
        return CoverageCalculator.intervals(sessions, scope.profile(), millis(scope.from()), millis(scope.to()));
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

    private static Long millis(Instant instant) {
        return instant == null ? null : instant.toEpochMilli();
    }
}
