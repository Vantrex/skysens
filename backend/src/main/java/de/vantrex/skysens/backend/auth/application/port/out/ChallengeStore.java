package de.vantrex.skysens.backend.auth.application.port.out;

import de.vantrex.skysens.backend.auth.domain.Challenge;
import java.util.Optional;

/** Pending login challenges. A challenge is single use. */
public interface ChallengeStore {

    /**
     * Creates a challenge for {@code username} with a random 128-bit nonce.
     *
     * @throws de.vantrex.skysens.backend.common.error.ApiException 503 when too many logins are pending
     */
    Challenge create(String username);

    /**
     * Removes the challenge and returns it if it existed and has not expired. Removal happens first, so a challenge
     * can be taken at most once even under concurrent requests.
     */
    Optional<Challenge> take(String challengeId);

    /** Drops expired challenges. */
    void purgeExpired();
}
