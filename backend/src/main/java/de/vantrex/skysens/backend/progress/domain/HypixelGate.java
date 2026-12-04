package de.vantrex.skysens.backend.progress.domain;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The request budget of the backend's Hypixel key and the pauses after errors. Thread-safe; times are epoch millis.
 *
 * <ul>
 *     <li>At most {@link #allowance()} = {@code limit * share} requests per sliding window. {@code limit} starts at the
 *     configured value and follows Hypixel's {@code RateLimit-Limit} header once one was seen, so a raised limit needs
 *     no restart.</li>
 *     <li>Hypixel's headers win: when {@code RateLimit-Remaining} shows that the key (all its users together) has
 *     used more than this feature's share, calls pause until {@code RateLimit-Reset}. That also covers a restart, which
 *     forgets the local count.</li>
 *     <li>429: pause until Hypixel's reset (also for a global throttle). 403: pause for the key-invalid pause.
 *     Unreachable or 5xx: pause with a backoff of 30 s, doubling up to 10 minutes, reset by the next success.</li>
 * </ul>
 */
public final class HypixelGate {

    static final long FIRST_BACKOFF_MILLIS = 30_000;
    static final long MAX_BACKOFF_MILLIS = 600_000;
    /** Pause after a 429 or a used-up budget when Hypixel sent no reset time. */
    static final long DEFAULT_THROTTLE_MILLIS = 60_000;

    private final long windowMillis;
    private final double share;
    private final long keyInvalidPauseMillis;
    private final Deque<Long> sent = new ArrayDeque<>();

    private int limit;
    private long pausedUntil;
    private HypixelAvailability pauseReason = HypixelAvailability.OK;
    private long backoffMillis;

    /**
     * @param limit                 requests per window granted to the key (until a header says otherwise)
     * @param windowMillis          length of Hypixel's window
     * @param share                 share of the limit this feature may use (0-1]
     * @param keyInvalidPauseMillis pause after Hypixel refused the key
     */
    public HypixelGate(int limit, long windowMillis, double share, long keyInvalidPauseMillis) {
        if (limit < 1 || windowMillis < 1 || share <= 0 || share > 1) {
            throw new IllegalArgumentException("limit and window must be positive, share in (0, 1]");
        }
        this.limit = limit;
        this.windowMillis = windowMillis;
        this.share = share;
        this.keyInvalidPauseMillis = keyInvalidPauseMillis;
    }

    /** Requests this feature may make per window. */
    public synchronized int allowance() {
        return Math.max(1, (int) Math.floor(limit * share));
    }

    /** The current state; {@link HypixelAvailability#OK} unless paused. */
    public synchronized HypixelAvailability availability(long now) {
        return now < pausedUntil ? pauseReason : HypixelAvailability.OK;
    }

    /** Takes one request from the budget; false while paused or when the window's allowance is used up. */
    public synchronized boolean tryAcquire(long now) {
        if (now < pausedUntil) {
            return false;
        }
        prune(now);
        if (sent.size() >= allowance()) {
            return false;
        }
        sent.addLast(now);
        return true;
    }

    /** Milliseconds until the next request may be possible (0 = now). */
    public synchronized long waitMillis(long now) {
        if (now < pausedUntil) {
            return pausedUntil - now;
        }
        prune(now);
        if (sent.size() >= allowance()) {
            return Math.max(0, sent.peekFirst() + windowMillis - now);
        }
        return 0;
    }

    /** Average time per request at the full allowance: how fast a queue drains. */
    public synchronized long millisPerRequest() {
        return Math.max(1, windowMillis / allowance());
    }

    /** A response with rate-limit headers (any status): adopts the limit, pauses if the key's share is used up. */
    public synchronized void onHeaders(long now, RateLimitInfo info) {
        if (info.limit() != null && info.limit() > 0) {
            limit = info.limit();
        }
        if (info.remaining() != null && info.remaining() <= limit - allowance()) {
            pause(now + resetMillis(info), HypixelAvailability.THROTTLED);
        }
    }

    /** A successful answer: ends the unreachable backoff. */
    public synchronized void onSuccess() {
        backoffMillis = 0;
        if (pauseReason == HypixelAvailability.DOWN) {
            pausedUntil = 0;
            pauseReason = HypixelAvailability.OK;
        }
    }

    /** 429 from Hypixel (the key's limit or a global throttle). */
    public synchronized void onThrottled(long now, RateLimitInfo info) {
        pause(now + resetMillis(info), HypixelAvailability.THROTTLED);
    }

    /** 403 from Hypixel: the key is invalid or revoked. */
    public synchronized void onKeyInvalid(long now) {
        pause(now + keyInvalidPauseMillis, HypixelAvailability.KEY_INVALID);
    }

    /** Hypixel can't be reached, timed out or answered 5xx. */
    public synchronized void onUnreachable(long now) {
        backoffMillis = backoffMillis == 0 ? FIRST_BACKOFF_MILLIS : Math.min(MAX_BACKOFF_MILLIS, backoffMillis * 2);
        pause(now + backoffMillis, HypixelAvailability.DOWN);
    }

    private static long resetMillis(RateLimitInfo info) {
        if (info.resetSeconds() == null || info.resetSeconds() < 0) {
            return DEFAULT_THROTTLE_MILLIS;
        }
        return Math.max(1_000, info.resetSeconds() * 1_000L);
    }

    /** Extends the pause; a later end wins, and its reason with it. */
    private void pause(long until, HypixelAvailability reason) {
        if (until > pausedUntil || reason == HypixelAvailability.KEY_INVALID) {
            pausedUntil = Math.max(until, pausedUntil);
            pauseReason = reason;
        }
    }

    private void prune(long now) {
        while (!sent.isEmpty() && sent.peekFirst() + windowMillis <= now) {
            sent.removeFirst();
        }
    }
}
