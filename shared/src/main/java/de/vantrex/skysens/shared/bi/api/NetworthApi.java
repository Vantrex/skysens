package de.vantrex.skysens.shared.bi.api;

/**
 * Values of {@link NetworthApiResponse} (status, reason) and {@link NetworthApiCategoryDto} (state, the extra
 * category). Part of the API contract: never rename one.
 */
public final class NetworthApi {

    /** The values are there (computed at {@code fetchedAt}, kept until {@code expiresAt}). */
    public static final String READY = "READY";
    /** Hypixel is being asked; ask again after {@code retryAfter} seconds. */
    public static final String PENDING = "PENDING";
    /** No values now, see the reason. */
    public static final String UNAVAILABLE = "UNAVAILABLE";

    /** Reason: the backend has no Hypixel API key, the view is off. */
    public static final String REASON_DISABLED = "DISABLED";
    /** Reason: Hypixel refused the backend's key. */
    public static final String REASON_KEY_INVALID = "KEY_INVALID";
    /** Reason: the backend's share of the key's requests is used up or Hypixel throttles; try after retryAfter. */
    public static final String REASON_THROTTLED = "THROTTLED";
    /** Reason: the Hypixel API can't be reached or fails. */
    public static final String REASON_DOWN = "DOWN";
    /** Reason: the backend has no prices yet (just started); try after retryAfter. */
    public static final String REASON_NO_PRICES = "NO_PRICES";
    /** Reason: Hypixel lists no current member of this profile who is the caller. */
    public static final String REASON_NOT_FOUND = "NOT_FOUND";
    /** Reason: anything else (Hypixel refused the request, the answer couldn't be valued). */
    public static final String REASON_ERROR = "ERROR";

    /** Category state: valued from the API. */
    public static final String STATE_OK = "OK";
    /** Category state: the member's API settings hide it (shown as "API off", never as 0). */
    public static final String STATE_API_OFF = "API_OFF";
    /** Category state: not asked from Hypixel this time (the museum when its request was not possible). */
    public static final String STATE_NOT_FETCHED = "NOT_FETCHED";

    /**
     * Category of the API view only (not a {@code NetworthCategories} key, the tracker has no such category): candy
     * and carnival mask inventories, farming and hunting toolkits.
     */
    public static final String CATEGORY_OTHER = "OTHER";

    private NetworthApi() {
    }
}
