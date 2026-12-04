package de.vantrex.skysens.backend.auth.adapter.out.memory;

import de.vantrex.skysens.backend.auth.application.port.out.ChallengeStore;
import de.vantrex.skysens.backend.auth.application.service.AuthProperties;
import de.vantrex.skysens.backend.auth.domain.Challenge;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Pending challenges, in memory (the backend runs as a single instance). A challenge is single use:
 * {@link #take(String)} removes it on the first attempt, successful or not.
 */
@Component
class InMemoryChallengeStore implements ChallengeStore {

    private final Clock clock;
    private final AuthProperties properties;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Challenge> challenges = new ConcurrentHashMap<>();

    InMemoryChallengeStore(Clock clock, AuthProperties properties) {
        this.clock = clock;
        this.properties = properties;
    }

    @Override
    public Challenge create(String username) {
        if (challenges.size() >= properties.maxPendingChallenges()) {
            purgeExpired();
            if (challenges.size() >= properties.maxPendingChallenges()) {
                throw new ApiException(ApiException.Status.SERVICE_UNAVAILABLE, ApiErrorCodes.UNAVAILABLE,
                        "Too many pending logins, try again shortly", 5);
            }
        }
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        Instant expiresAt = clock.instant().plus(properties.challengeTtl());
        Challenge challenge = new Challenge(UUID.randomUUID().toString(), username,
                HexFormat.of().formatHex(nonce), expiresAt);
        challenges.put(challenge.id(), challenge);
        return challenge;
    }

    @Override
    public Optional<Challenge> take(String challengeId) {
        if (challengeId == null) {
            return Optional.empty();
        }
        Challenge challenge = challenges.remove(challengeId);
        if (challenge == null || challenge.isExpired(clock.instant())) {
            return Optional.empty();
        }
        return Optional.of(challenge);
    }

    @Override
    public void purgeExpired() {
        Instant now = clock.instant();
        challenges.values().removeIf(challenge -> challenge.isExpired(now));
    }
}
