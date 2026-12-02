package de.vantrex.skysens.shared.bi.api;

/**
 * Full request paths of the BI REST API, relative to the backend origin. The paths are persisted names
 * (see {@code docs/architecture/bi.md#persisted-names}): never rename one, add a new path instead.
 */
public final class ApiPaths {

    /** Prefix of every v1 path. */
    public static final String V1 = "/api/" + ApiVersion.V1;

    /** Prefix of the auth endpoints, which are the only v1 paths that need no bearer token. */
    public static final String AUTH = V1 + "/auth";

    public static final String AUTH_CHALLENGE = AUTH + "/challenge";
    public static final String AUTH_VERIFY = AUTH + "/verify";
    /** Dev login, only on a backend with {@code skysens.auth.dev-login=true} and only from loopback. */
    public static final String AUTH_DEV = AUTH + "/dev";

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

    private ApiPaths() {
    }
}
