package de.vantrex.skysens.shared.bi.api;

/**
 * Full request paths of the BI REST API, relative to the backend origin. The paths are persisted names
 * (see {@code docs/architecture/bi.md#persisted-names}): never rename one, add a new path instead.
 */
public final class ApiPaths {

    /** Prefix of every v1 path. */
    public static final String V1 = "/api/" + ApiVersion.V1;

    /** Prefix of the auth endpoints, which need no bearer token (like {@link #PUBLIC}), except {@link #AUTH_REFRESH}. */
    public static final String AUTH = V1 + "/auth";

    public static final String AUTH_CHALLENGE = AUTH + "/challenge";
    public static final String AUTH_VERIFY = AUTH + "/verify";
    /** Dev login, only on a backend with {@code skysens.auth.dev-login=true} and only from loopback. */
    public static final String AUTH_DEV = AUTH + "/dev";
    /**
     * {@code POST}, no body, bearer = the current, still valid backend token: a fresh token for the same player and
     * login session, without Mojang. Refused (401 {@link ApiErrorCodes#SESSION_EXPIRED}) once the session's Mojang
     * login is older than the backend's maximum session age.
     */
    public static final String AUTH_REFRESH = AUTH + "/refresh";

    /** {@code POST}: ingest an {@link EventBatch}. {@code GET}: raw events, paged ({@link EventPage}). */
    public static final String EVENTS = V1 + "/events";
    /** {@code GET}: the caller's known profiles ({@link ProfileDto} list). */
    public static final String PROFILES = V1 + "/profiles";

    public static final String STATS = V1 + "/stats";
    /** {@code GET}: {@link TotalsResponse}. */
    public static final String STATS_TOTALS = STATS + "/totals";
    /** {@code GET}: {@link BreakdownResponse}. */
    public static final String STATS_BREAKDOWN = STATS + "/breakdown";
    /** {@code GET}: {@link SeriesResponse}. */
    public static final String STATS_SERIES = STATS + "/series";
    /** {@code GET}: {@link LatestResponse}. */
    public static final String STATS_LATEST = STATS + "/latest";
    /** {@code GET}: {@link CoverageResponse}, the tracked intervals. */
    public static final String STATS_COVERAGE = STATS + "/coverage";

    /** {@code DELETE}: delete the caller's data ({@link DeleteResult}); optional {@link QueryParams#PROFILE}. */
    public static final String ME_DATA = V1 + "/me/data";

    /** {@code GET}: the caller's account ({@link AccountDto}), e.g. whether they are premium. */
    /** Request header of the mod on every backend call: its version (T065). Optional; older builds send none. */
    public static final String VERSION_HEADER = "X-SkySens-Version";
    public static final String ME = V1 + "/me";
    /**
     * {@code PUT}: share the caller's player scale ({@link PlayerScaleRequest}, 204; 403 if not premium).
     * {@code DELETE}: stop sharing it (204).
     */
    public static final String ME_PLAYER_SCALE = ME + "/player-scale";
    /**
     * {@code GET}: the caller's current SkyBlock collections and crafted-minion progress from the Hypixel API
     * ({@link SkyblockProgressDto}); optional {@link QueryParams#PROFILE} (else the profile selected in game).
     */
    public static final String ME_SKYBLOCK_PROGRESS = ME + "/skyblock/progress";

    /** Prefix of the v1 paths that need no bearer token besides {@link #AUTH}: public, cacheable reads. */
    public static final String PUBLIC = V1 + "/public";
    /** {@code GET}, no login: {@link SharedPlayerScales}, with {@code ETag} and {@code Cache-Control}. */
    public static final String PUBLIC_PLAYER_SCALES = PUBLIC + "/player-scales";

    /** Prefix of the networth read endpoints (T074). */
    public static final String NETWORTH = V1 + "/networth";
    /** {@code GET}: {@link NetworthLatestResponse}; {@link QueryParams#PROFILE} required, {@link QueryParams#MEMBER}, {@link QueryParams#TO}. */
    public static final String NETWORTH_LATEST = NETWORTH + "/latest";
    /** {@code GET}: {@link NetworthSeriesResponse}; profile, member, from, to, bucket, tz. */
    public static final String NETWORTH_SERIES = NETWORTH + "/series";
    /** {@code GET}: {@link NetworthItemsResponse}; profile, member, mode, nonCosmetic, noSoulbound, container, limit, offset. */
    public static final String NETWORTH_ITEMS = NETWORTH + "/items";
    /**
     * {@code GET}: {@link NetworthApiResponse}, the networth computed now from the Hypixel profile API (T085);
     * {@link QueryParams#PROFILE} required. Asked again after {@code retryAfter} while {@link NetworthApi#PENDING}.
     */
    public static final String NETWORTH_HYPIXEL = NETWORTH + "/hypixel";

    /** Prefix of the price feed endpoints (T074), authenticated (not under {@link #PUBLIC}). */
    public static final String PRICES = V1 + "/prices";
    /**
     * {@code GET}: the market price map ({@link PriceFeedHeaders}); gzip body, {@code ETag} / {@code If-None-Match}
     * (304), {@link PriceFeedHeaders#FETCHED_AT}.
     */
    public static final String PRICES_MARKET = PRICES + "/market";
    /** {@code GET}: {@link NetworthCatalogResponse}; same caching as {@link #PRICES_MARKET}. */
    public static final String PRICES_CATALOG = PRICES + "/catalog";

    /**
     * {@code GET}, no login: the newest Hypixel Team patch notes of the SkyBlock alpha and patch notes forums with the
     * items they name and order suggestions ({@link PatchNotesResponse}, T087); optional {@link QueryParams#LIMIT}.
     * {@code ETag} / {@code If-None-Match} (304), rate limited per address.
     */
    public static final String PUBLIC_PATCH_NOTES = PUBLIC + "/patch-notes";

    /**
     * WebSocket (login: the bearer token on the handshake): the backend pushes JSON messages to the mod, e.g.
     * {@link PatchNotePush} when a new patch note appears (T087). Text frames only; the mod never sends anything.
     */
    public static final String PUSH = V1 + "/push";

    /** {@code GET /coop/{profileId}}: the caller's sharing state of that profile ({@link CoopStateDto}). */
    public static final String COOP_PROFILE = V1 + "/coop/{profileId}";
    /**
     * {@code PUT /coop/{profileId}/share}: replaces the caller's share grant for that profile ({@link ShareRequest},
     * answers {@link ShareResult}).
     */
    public static final String COOP_SHARE = COOP_PROFILE + "/share";

    /** {@link #COOP_PROFILE} for one profile. */
    public static String coop(String profileId) {
        return V1 + "/coop/" + profileId;
    }

    /** {@link #COOP_SHARE} for one profile. */
    public static String coopShare(String profileId) {
        return coop(profileId) + "/share";
    }

    private ApiPaths() {
    }
}
