package de.vantrex.skysens.shared.bi.api;

/**
 * Query parameter names and special values of the BI read endpoints (see {@code docs/architecture/bi.md#rest-api-v1}).
 * Persisted names: never rename one.
 */
public final class QueryParams {

    /** SkyBlock profile UUID, or {@link #PROFILE_UNKNOWN}. Absent: all profiles. */
    public static final String PROFILE = "profile";
    /** Start of the range, epoch millis, inclusive. Absent: no lower bound. Filters on {@code occurredAt}. */
    public static final String FROM = "from";
    /** End of the range, epoch millis, exclusive. Absent: no upper bound. */
    public static final String TO = "to";
    /**
     * Comma-separated type filter. An entry ending in {@code .} is a prefix ({@code profit.} matches
     * {@code profit.gain}), any other entry is an exact type. Absent: all types.
     */
    public static final String TYPES = "types";
    /** One exact event type (breakdown, series, latest). */
    public static final String TYPE = "type";
    /** Exact {@code key} filter (series, latest). */
    public static final String KEY = "key";
    /** Whose data: absent or the caller's UUID = the caller, {@link #MEMBER_ALL} = everyone visible, or a member UUID. */
    public static final String MEMBER = "member";
    /** A {@link StatsGroupBy} name (breakdown). */
    public static final String GROUP_BY = "groupBy";
    /** A {@link SeriesBucket} name (series). */
    public static final String BUCKET = "bucket";
    /**
     * IANA time zone id ({@code Europe/Berlin}) the series buckets are aligned to: local hours, local midnight, weeks
     * from Monday 00:00 local, DST included. Absent: {@code UTC}.
     */
    public static final String TZ = "tz";
    /**
     * {@code true}: every series point also carries {@link SeriesPoint#last()}, the newest {@code SNAPSHOT} reading in
     * the bucket (purse over time). Absent or {@code false}: not computed.
     */
    public static final String LAST = "last";
    /**
     * {@code <name>:<value>}: only events whose attributes hold exactly this pair, e.g. {@code slayerBoss:REVENANT_5}
     * (totals, breakdown, series, events). Name: a letter, then letters, digits and {@code _}; value: letters, digits,
     * space and {@code _ . : ; , + -}. Attributes are filtered on, never grouped or summed.
     */
    public static final String ATTR = "attr";
    /** Maximum rows (breakdown) or page size (events). */
    public static final String LIMIT = "limit";
    /** Opaque {@link EventPage#nextCursor()} of the previous page (events). */
    public static final String CURSOR = "cursor";

    // Networth (T074/T075)
    /** {@link NetworthPriceMode} name ({@code BO} or {@code IB}) of {@code GET /networth/items}. */
    public static final String MODE = "mode";
    /** {@code true}: sort and show the non-cosmetic value (networth items). */
    public static final String NON_COSMETIC = "nonCosmetic";
    /** {@code true}: leave soulbound out (networth items). */
    public static final String NO_SOULBOUND = "noSoulbound";
    /** Container key filter (networth items). */
    public static final String CONTAINER = "container";
    /** Rows to skip (networth items). */
    public static final String OFFSET = "offset";

    /** {@link #PROFILE} value for events without a profile (legacy import, profile not known yet when recorded). */
    public static final String PROFILE_UNKNOWN = "unknown";
    /** {@link #MEMBER} value for the co-op total: the caller plus every member who shares with them. */
    public static final String MEMBER_ALL = "ALL";

    private QueryParams() {
    }
}
