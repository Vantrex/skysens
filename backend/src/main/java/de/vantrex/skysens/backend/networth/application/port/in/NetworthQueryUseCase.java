package de.vantrex.skysens.backend.networth.application.port.in;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.networth.domain.ItemFilter;
import de.vantrex.skysens.backend.query.domain.MemberSelector;
import de.vantrex.skysens.shared.bi.api.NetworthItemsResponse;
import de.vantrex.skysens.shared.bi.api.NetworthLatestResponse;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesResponse;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

/**
 * The networth read endpoints. {@code member} is resolved like the stats endpoints (query's
 * {@code ResolveScopeUseCase}: same 403 rules, same co-op grants).
 */
public interface NetworthQueryUseCase {

    /** {@code GET /networth/latest}: the newest readings before {@code to} ({@code null}: now). */
    NetworthLatestResponse latest(AuthenticatedPlayer caller, UUID profile, MemberSelector member, Instant to);

    /** {@code GET /networth/series}: per bucket with a reading, the state at its end (carried forward). */
    NetworthSeriesResponse series(AuthenticatedPlayer caller, UUID profile, MemberSelector member, Instant from,
            Instant to, SeriesBucket bucket, ZoneId zone);

    /** {@code GET /networth/items}: the current item set, sorted and paged. */
    NetworthItemsResponse items(AuthenticatedPlayer caller, UUID profile, MemberSelector member, ItemFilter filter,
            int limit, int offset);
}
