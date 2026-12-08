package de.vantrex.skysens.backend.progress.application.port.out;

import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.RateLimitInfo;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Hypixel API. The key stays inside the implementation: it is only ever sent as the {@code API-Key} header and
 * never logged or returned.
 */
public interface HypixelApi {

    /** Whether a key is configured; without one the feature is off and nothing is ever requested. */
    boolean configured();

    /**
     * {@code GET /v2/skyblock/profiles?uuid=<player>} (keyed, costs one request of the budget): the profiles the player
     * is a current member of. Never throws for Hypixel's answers or network errors; they are results.
     */
    ProfilesResult profiles(UUID player);

    /**
     * {@code GET /v2/skyblock/profiles?uuid=<player>} as a whole (keyed, one request of the budget), inventories
     * included, as a plain Java tree. Never throws for Hypixel's answers or network errors.
     */
    TreeResult profilesTree(UUID player);

    /** {@code GET /v2/skyblock/museum?profile=<profileId>} as a plain Java tree (keyed, one request of the budget). */
    TreeResult museumTree(UUID profileId);

    /**
     * The collection and minion lists ({@code /v2/resources/skyblock/collections} and {@code .../items}; no key, no
     * budget).
     *
     * @throws HypixelUnavailableException if they can't be loaded now
     */
    Catalogs catalogs();

    /** Outcome of {@link #profiles(UUID)}. */
    sealed interface ProfilesResult {

        /** Hypixel's rate-limit headers of the answer ({@link RateLimitInfo#NONE} without an answer). */
        RateLimitInfo rateLimit();

        /** 200: the player's profiles (empty if they have none). */
        record Ok(List<SkyblockProfile> profiles, RateLimitInfo rateLimit) implements ProfilesResult {
        }

        /** 429: the key's limit or a global throttle ({@code global}). */
        record Throttled(boolean global, RateLimitInfo rateLimit) implements ProfilesResult {
        }

        /** 403: the key is invalid or revoked. */
        record KeyInvalid(RateLimitInfo rateLimit) implements ProfilesResult {
        }

        /** No answer, a timeout, 5xx or an unreadable body: Hypixel is down. */
        record Unreachable(String reason, RateLimitInfo rateLimit) implements ProfilesResult {
        }

        /** Another refusal (400, 422, ...) that is about this request, not about Hypixel or the key. */
        record Rejected(int status, RateLimitInfo rateLimit) implements ProfilesResult {
        }
    }

    /** Outcome of {@link #profilesTree(UUID)} and {@link #museumTree(UUID)}. */
    sealed interface TreeResult {

        RateLimitInfo rateLimit();

        /** 200 with {@code success: true}: the body as {@code Map}/{@code List}/scalars. */
        record Ok(Map<String, Object> body, RateLimitInfo rateLimit) implements TreeResult {
        }

        /** Anything else, as the same cases as a profiles request (never {@link ProfilesResult.Ok}). */
        record Failed(ProfilesResult failure) implements TreeResult {
            @Override
            public RateLimitInfo rateLimit() {
                return failure.rateLimit();
            }
        }
    }

    /** A request without a key failed (resources). */
    class HypixelUnavailableException extends RuntimeException {
        public HypixelUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
