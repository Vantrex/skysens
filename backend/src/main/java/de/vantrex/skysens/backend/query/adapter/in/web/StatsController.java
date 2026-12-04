package de.vantrex.skysens.backend.query.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.backend.query.application.port.in.StatsQueryUseCase;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.TimeBuckets;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoverageResponse;
import de.vantrex.skysens.shared.bi.api.LatestResponse;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.SeriesResponse;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import de.vantrex.skysens.shared.bi.api.TotalsResponse;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import java.time.ZoneId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The aggregate endpoints under {@code /api/v1/stats}. All of them are generic over event types, so a new category
 * needs no new endpoint. See {@code docs/architecture/bi.md#rest-api-v1}.
 */
@RestController
public class StatsController {

    private final StatsQueryUseCase stats;

    StatsController(StatsQueryUseCase stats) {
        this.stats = stats;
    }

    @GetMapping(ApiPaths.STATS_TOTALS)
    public TotalsResponse totals(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.TYPES, required = false) String types,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.ATTR, required = false) String attr) {
        return stats.totals(player, ScopeParams.parse(profile, from, to, types, member, attr));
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
        String eventType = EventScope.requireType(type);
        StatsGroupBy grouping = Params.enumValue(QueryParams.GROUP_BY, groupBy, StatsGroupBy.class, StatsGroupBy.KEY);
        int rows = Params.limit(limit, EventLimits.DEFAULT_BREAKDOWN_ROWS, EventLimits.MAX_BREAKDOWN_ROWS);
        return stats.breakdown(player, ScopeParams.parse(profile, from, to, null, member, attr), eventType, grouping,
                rows);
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
        String eventType = EventScope.requireType(type);
        boolean withLast = Params.flag(QueryParams.LAST, last);
        SeriesBucket size = Params.enumValue(QueryParams.BUCKET, bucket, SeriesBucket.class, SeriesBucket.DAY);
        ZoneId zone = TimeBuckets.zone(tz);
        return stats.series(player, ScopeParams.parse(profile, from, to, null, member, attr), eventType,
                ScopeParams.key(key), size, zone, withLast);
    }

    @GetMapping(ApiPaths.STATS_LATEST)
    public LatestResponse latest(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.TYPE, required = false) String type,
            @RequestParam(name = QueryParams.KEY, required = false) String key) {
        String eventType = EventScope.requireType(type);
        return stats.latest(player, ScopeParams.parse(profile, from, to, null, member, null), eventType,
                ScopeParams.key(key));
    }

    @GetMapping(ApiPaths.STATS_COVERAGE)
    public CoverageResponse coverage(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member) {
        return stats.coverage(player, ScopeParams.parse(profile, from, to, null, member, null));
    }
}
