package de.vantrex.skysens.shared.bi.api;

/**
 * Values of {@link SkyblockProgressDto#status()} and {@link SkyblockProgressDto#unavailableReason()}. Part of the API
 * contract: never rename one.
 */
public final class SkyblockProgressStatus {

    /** The data is younger than the refresh interval; nothing is fetched. */
    public static final String FRESH = "FRESH";
    /** The data is older than the refresh interval and a new fetch is queued; ask again after the retry time. */
    public static final String REFRESHING = "REFRESHING";
    /** There is no data yet and a fetch is queued; ask again after the retry time. */
    public static final String QUEUED = "QUEUED";
    /** No fetch is possible now (see the reason); the data, if any, is the last one fetched. */
    public static final String UNAVAILABLE = "UNAVAILABLE";

    /** Reason: the backend has no Hypixel API key, the feature is off. */
    public static final String REASON_DISABLED = "DISABLED";
    /** Reason: Hypixel refused the backend's key. */
    public static final String REASON_KEY_INVALID = "KEY_INVALID";
    /** Reason: the Hypixel API can't be reached or fails; a queued fetch is retried. */
    public static final String REASON_DOWN = "DOWN";
    /** Reason: Hypixel refused the request for this player; retried later. */
    public static final String REASON_ERROR = "ERROR";

    private SkyblockProgressStatus() {
    }
}
