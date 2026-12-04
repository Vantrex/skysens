package de.vantrex.skysens.backend.progress.domain;

/**
 * Hypixel's {@code RateLimit-*} response headers; each {@code null} when missing or not a number.
 *
 * @param limit        {@code RateLimit-Limit}: requests the key may make per window
 * @param remaining    {@code RateLimit-Remaining}: requests left in the current window (all users of the key)
 * @param resetSeconds {@code RateLimit-Reset}: seconds until the window resets
 */
public record RateLimitInfo(Integer limit, Integer remaining, Integer resetSeconds) {

    /** No headers. */
    public static final RateLimitInfo NONE = new RateLimitInfo(null, null, null);
}
