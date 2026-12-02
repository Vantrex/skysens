package de.vantrex.skysens.backend.query;

import de.vantrex.skysens.backend.auth.AuthenticatedPlayer;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoverageResponse;
import de.vantrex.skysens.shared.bi.api.LatestResponse;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.SeriesResponse;
import de.vantrex.skysens.shared.bi.api.SnapshotDto;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import de.vantrex.skysens.shared.bi.api.TotalsResponse;
import de.vantrex.skysens.shared.bi.api.TrackedInterval;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The aggregate endpoints under {@code /api/v1/stats}. All of them are generic over event types, so a new category
 * needs no new endpoint. See {@code docs/architecture/bi.md#rest-api-v1}.
 */
@RestController
public class StatsController {

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {
    };

    private final ScopeFactory scopes;
    private final StatsRepository stats;
    private final CoverageService coverage;
    private final JsonMapper json;

    public StatsController(ScopeFactory scopes, StatsRepository stats, CoverageService coverage, JsonMapper json) {
        this.scopes = scopes;
        this.stats = stats;
        this.coverage = coverage;
        this.json = json;
    }

    @GetMapping(ApiPaths.STATS_TOTALS)
    public TotalsResponse totals(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.TYPES, required = false) String types,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.ATTR, required = false) String attr) {
        EventScope scope = scopes.scope(player, profile, from, to, types, member, attr);
        long trackedMs = CoverageCalculator.totalMs(coverage.intervals(scope));
        return new TotalsResponse(millis(scope.from()), millis(scope.to()), trackedMs, stats.totals(scope));
    }

    @GetMapping(ApiPaths.STATS_BREAKDOWN)
    public BreakdownResponse breakdown(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.ATTR, required = false) String attr,
            @RequestParam(name = QueryParams.TYPE, required = false) String type,
            @RequestParam(name = QueryParams.GROUP_BY, required = false) String groupBy,
            @RequestParam(name = QueryParams.LIMIT, required = false) String limit) {
        String eventType = QueryParser.type(type);
        StatsGroupBy grouping = QueryParser.enumValue(QueryParams.GROUP_BY, groupBy, StatsGroupBy.class, StatsGroupBy.KEY);
        int rows = QueryParser.limit(limit, EventLimits.DEFAULT_BREAKDOWN_ROWS, EventLimits.MAX_BREAKDOWN_ROWS);
        EventScope scope = scopes.scope(player, profile, from, to, null, member, attr);
        return new BreakdownResponse(eventType, grouping.name(), stats.breakdown(scope, eventType, grouping, rows));
    }

    @GetMapping(ApiPaths.STATS_SERIES)
    public SeriesResponse series(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.ATTR, required = false) String attr,
            @RequestParam(name = QueryParams.TYPE, required = false) String type,
            @RequestParam(name = QueryParams.KEY, required = false) String key,
            @RequestParam(name = QueryParams.BUCKET, required = false) String bucket,
            @RequestParam(name = QueryParams.TZ, required = false) String tz,
            @RequestParam(name = QueryParams.LAST, required = false) String last) {
        String eventType = QueryParser.type(type);
        boolean withLast = QueryParser.flag(QueryParams.LAST, last);
        SeriesBucket size = QueryParser.enumValue(QueryParams.BUCKET, bucket, SeriesBucket.class, SeriesBucket.DAY);
        ZoneId zone = QueryParser.zone(tz);
        EventScope scope = scopes.scope(player, profile, from, to, null, member, attr);
        String keyFilter = key == null || key.isEmpty() ? null : key;
        return new SeriesResponse(eventType, keyFilter, size.name(),
                stats.series(scope, eventType, keyFilter, size, zone, withLast), zone.getId());
    }

    @GetMapping(ApiPaths.STATS_LATEST)
    public LatestResponse latest(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.TYPE, required = false) String type,
            @RequestParam(name = QueryParams.KEY, required = false) String key) {
        String eventType = QueryParser.type(type);
        EventScope scope = scopes.scope(player, profile, from, to, null, member);
        String keyFilter = key == null || key.isEmpty() ? null : key;
        List<SnapshotDto> snapshots = stats.latest(scope, eventType, keyFilter).stream()
                .map(s -> new SnapshotDto(s.member().toString(), s.key(), s.amount(),
                        s.occurredAt().toInstant().toEpochMilli(),
                        s.attributes() == null ? null : json.readValue(s.attributes(), ATTRIBUTES)))
                .toList();
        return new LatestResponse(eventType, snapshots);
    }

    @GetMapping(ApiPaths.STATS_COVERAGE)
    public CoverageResponse coverage(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member) {
        EventScope scope = scopes.scope(player, profile, from, to, null, member);
        List<CoverageCalculator.Interval> intervals = coverage.intervals(scope);
        return new CoverageResponse(
                intervals.stream().map(i -> new TrackedInterval(i.from(), i.to(), i.member().toString())).toList(),
                CoverageCalculator.totalMs(intervals));
    }

    private static Long millis(java.time.Instant instant) {
        return instant == null ? null : instant.toEpochMilli();
    }
}
