package de.vantrex.skysens.backend.networth.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.backend.networth.application.port.in.HypixelNetworthUseCase;
import de.vantrex.skysens.backend.networth.application.port.in.NetworthQueryUseCase;
import de.vantrex.skysens.backend.networth.domain.ItemFilter;
import de.vantrex.skysens.backend.query.domain.MemberSelector;
import de.vantrex.skysens.backend.query.domain.TimeBuckets;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.NetworthApiResponse;
import de.vantrex.skysens.shared.bi.api.NetworthItemsResponse;
import de.vantrex.skysens.shared.bi.api.NetworthLatestResponse;
import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesResponse;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The networth read endpoints under {@code /api/v1/networth}, see {@code docs/architecture/networth.md#rest-api}.
 * Malformed parameters are a 400; a member who doesn't share the profile is a 403 (decided in the use case).
 */
@RestController
public class NetworthController {

    private final NetworthQueryUseCase networth;
    private final HypixelNetworthUseCase hypixelNetworth;

    NetworthController(NetworthQueryUseCase networth, HypixelNetworthUseCase hypixelNetworth) {
        this.networth = networth;
        this.hypixelNetworth = hypixelNetworth;
    }

    /** The Networth (API) view: computed now from the Hypixel profile API, see {@link HypixelNetworthUseCase}. */
    @GetMapping(ApiPaths.NETWORTH_HYPIXEL)
    public NetworthApiResponse hypixel(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile) {
        return hypixelNetworth.networth(player.uuid(), profile(profile));
    }

    @GetMapping(ApiPaths.NETWORTH_LATEST)
    public NetworthLatestResponse latest(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.TO, required = false) String to) {
        UUID profileId = profile(profile);
        Instant toInstant = Params.instant(QueryParams.TO, to);
        return networth.latest(player, profileId, MemberSelector.parse(member), toInstant);
    }

    @GetMapping(ApiPaths.NETWORTH_SERIES)
    public NetworthSeriesResponse series(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.BUCKET, required = false) String bucket,
            @RequestParam(name = QueryParams.TZ, required = false) String tz) {
        UUID profileId = profile(profile);
        Instant fromInstant = Params.instant(QueryParams.FROM, from);
        Instant toInstant = Params.instant(QueryParams.TO, to);
        Params.range(fromInstant, toInstant);
        SeriesBucket size = Params.enumValue(QueryParams.BUCKET, bucket, SeriesBucket.class, SeriesBucket.DAY);
        ZoneId zone = TimeBuckets.zone(tz);
        return networth.series(player, profileId, MemberSelector.parse(member), fromInstant, toInstant, size, zone);
    }

    @GetMapping(ApiPaths.NETWORTH_ITEMS)
    public NetworthItemsResponse items(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.MODE, required = false) String mode,
            @RequestParam(name = QueryParams.NON_COSMETIC, required = false) String nonCosmetic,
            @RequestParam(name = QueryParams.NO_SOULBOUND, required = false) String noSoulbound,
            @RequestParam(name = QueryParams.CONTAINER, required = false) String container,
            @RequestParam(name = QueryParams.LIMIT, required = false) String limit,
            @RequestParam(name = QueryParams.OFFSET, required = false) String offset) {
        UUID profileId = profile(profile);
        ItemFilter filter = new ItemFilter(
                Params.enumValue(QueryParams.MODE, mode, NetworthPriceMode.class, NetworthPriceMode.BO),
                Params.flag(QueryParams.NON_COSMETIC, nonCosmetic),
                Params.flag(QueryParams.NO_SOULBOUND, noSoulbound),
                container(container));
        int rows = Params.limit(limit, EventLimits.DEFAULT_NETWORTH_ITEMS_PAGE, EventLimits.MAX_NETWORTH_ITEMS_PAGE);
        return networth.items(player, profileId, MemberSelector.parse(member), filter, rows, offset(offset));
    }

    /** Networth is per profile: {@code profile} is a required UUID ({@code unknown} has no networth). */
    private static UUID profile(String value) {
        if (value == null || value.isBlank()) {
            throw ApiException.invalid(QueryParams.PROFILE + " is required");
        }
        return Params.uuid(QueryParams.PROFILE, value);
    }

    /** A container key ({@code ENDER_CHEST_3}), or {@code null}. */
    private static String container(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        if (value.length() > 64 || !value.matches("[A-Za-z0-9_]+")) {
            throw ApiException.invalid(QueryParams.CONTAINER + " must be a container key such as ENDER_CHEST_3");
        }
        return value;
    }

    /** Rows to skip, 0 if absent. */
    private static int offset(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            int offset = Integer.parseInt(value.trim());
            if (offset >= 0) {
                return offset;
            }
        } catch (NumberFormatException e) {
            // falls through
        }
        throw ApiException.invalid(QueryParams.OFFSET + " must be 0 or more");
    }
}
