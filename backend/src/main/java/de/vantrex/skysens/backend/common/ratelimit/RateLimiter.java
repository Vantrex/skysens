package de.vantrex.skysens.backend.common.ratelimit;

import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory fixed-window rate limiter: at most {@code limit} hits per key and window. Good enough while the backend
 * runs as a single instance. Expired windows are removed by {@link #purgeExpired()}.
 */
public class RateLimiter {

    private final Clock clock;
    private final long windowMillis;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimiter(Clock clock, Duration window) {
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("window must be positive");
        }
        this.clock = clock;
        this.windowMillis = window.toMillis();
    }

    /**
     * Counts one hit for {@code key}.
     *
     * @throws ApiException 429 with {@code Retry-After} when the key is over its limit in the current window
     */
    public void acquire(String key, int limit) {
        Window window = record(key);
        if (window.hits > limit) {
            throw tooManyRequests(window, clock.millis());
        }
    }

    private Window record(String key) {
        long now = clock.millis();
        return windows.compute(key, (k, current) -> {
            if (current == null || now >= current.end) {
                return new Window(now + windowMillis, 1);
            }
            return new Window(current.end, current.hits + 1);
        });
    }

    private static ApiException tooManyRequests(Window window, long now) {
        long retryAfter = Math.max(1, (window.end - now + 999) / 1000);
        return new ApiException(ApiException.Status.TOO_MANY_REQUESTS, ApiErrorCodes.RATE_LIMITED,
                "Too many requests, try again later", retryAfter);
    }

    /** Removes windows that have ended. */
    public void purgeExpired() {
        long now = clock.millis();
        windows.values().removeIf(window -> now >= window.end);
    }

    int size() {
        return windows.size();
    }

    private record Window(long end, int hits) {
    }
}
