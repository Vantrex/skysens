package de.vantrex.skysens.backend.query.application.port.in;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoverageResponse;
import de.vantrex.skysens.shared.bi.api.LatestResponse;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.SeriesResponse;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import de.vantrex.skysens.shared.bi.api.TotalsResponse;
import java.time.ZoneId;

/**
 * The aggregate reads under {@code /api/v1/stats}, generic over event types. See
 * {@code docs/architecture/bi.md#rest-api-v1}. Other members' data is only visible within a co-op share grant.
 */
public interface StatsQueryUseCase {

    /** Sums per type, plus the tracked time of the range. */
    TotalsResponse totals(AuthenticatedPlayer caller, ScopeRequest scope);

    /** Sums of one type per group, by coins descending. */
    BreakdownResponse breakdown(AuthenticatedPlayer caller, ScopeRequest scope, String type, StatsGroupBy groupBy,
            int limit);

    /** Sums of one type (and optionally one key) per bucket aligned in {@code zone}. */
    SeriesResponse series(AuthenticatedPlayer caller, ScopeRequest scope, String type, String key, SeriesBucket bucket,
            ZoneId zone, boolean withLast);

    /** The latest SNAPSHOT of the type per member and key. */
    LatestResponse latest(AuthenticatedPlayer caller, ScopeRequest scope, String type, String key);

    /** The tracked intervals of the range. */
    CoverageResponse coverage(AuthenticatedPlayer caller, ScopeRequest scope);
}
