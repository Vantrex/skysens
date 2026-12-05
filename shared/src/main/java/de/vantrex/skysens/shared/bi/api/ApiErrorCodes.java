package de.vantrex.skysens.shared.bi.api;

/** Values of {@link ApiError#code()}. They are part of the API contract: never rename one. */
public final class ApiErrorCodes {

    /** 400: the request body or a parameter is invalid. */
    public static final String INVALID_REQUEST = "invalid_request";
    /** 401: bearer token missing, malformed, expired or not signed by this backend. */
    public static final String UNAUTHORIZED = "unauthorized";
    /** 401: the challenge is unknown, expired or was already used. Request a new one. */
    public static final String CHALLENGE_INVALID = "challenge_invalid";
    /** 401: Mojang says the player did not join with the derived serverId. */
    public static final String NOT_JOINED = "not_joined";
    /** 401 on {@code /auth/refresh}: the login session is too old to renew; log in with Mojang again. */
    public static final String SESSION_EXPIRED = "session_expired";
    /** 403: the caller may not do this (e.g. dev login from a non-loopback address). */
    public static final String FORBIDDEN = "forbidden";
    /** 403: only premium players may do this (e.g. share their player scale). */
    public static final String NOT_PREMIUM = "not_premium";
    /** 404: no such endpoint or resource. */
    public static final String NOT_FOUND = "not_found";
    /** 413: the event batch has more than 500 events or more than 1 MiB; split it. */
    public static final String PAYLOAD_TOO_LARGE = "payload_too_large";
    /** 429: too many requests; see the {@code Retry-After} header. */
    public static final String RATE_LIMITED = "rate_limited";
    /** 502: Mojang's session server could not be reached or answered unexpectedly. */
    public static final String SESSION_SERVER_UNAVAILABLE = "session_server_unavailable";
    /** 503: the backend is temporarily unable to handle the request. */
    public static final String UNAVAILABLE = "unavailable";
    /** 500: unexpected server error. */
    public static final String INTERNAL = "internal";

    private ApiErrorCodes() {
    }
}
