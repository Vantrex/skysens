package de.vantrex.skysens.backend.progress.domain;

import java.util.Map;

/**
 * Outcome of one keyed Hypixel request made on behalf of another feature (networth's API view): the whole answer as a
 * plain Java tree, or why there is none. Never stored by progress.
 */
public sealed interface HypixelFetch {

    /**
     * 200 with {@code success: true}.
     *
     * @param body the answer as Jackson reads JSON into plain Java: {@code Map} (insertion ordered), {@code List},
     *             {@code String}, {@code Integer}/{@code Long}/{@code Double}, {@code Boolean}, {@code null}
     */
    record Ok(Map<String, Object> body) implements HypixelFetch {
    }

    /**
     * No request was made or Hypixel couldn't answer it now: no key ({@link HypixelAvailability#DISABLED}), the key is
     * refused, the budget is used up or Hypixel throttles ({@link HypixelAvailability#THROTTLED}), or Hypixel is down.
     *
     * @param reason            never {@link HypixelAvailability#OK}
     * @param retryAfterSeconds when asking again may work
     */
    record Unavailable(HypixelAvailability reason, int retryAfterSeconds) implements HypixelFetch {
    }

    /** Hypixel refused this request (400, 404, 422, ...): about the request, not about Hypixel or the key. */
    record Rejected(int status) implements HypixelFetch {
    }
}
