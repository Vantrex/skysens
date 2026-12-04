package de.vantrex.skysens.backend.auth.application.service;

import de.vantrex.skysens.backend.auth.application.port.in.LoginUseCase;
import de.vantrex.skysens.backend.auth.application.port.out.ChallengeStore;
import de.vantrex.skysens.backend.auth.application.port.out.SessionServer;
import de.vantrex.skysens.backend.auth.application.port.out.SessionServerException;
import de.vantrex.skysens.backend.auth.application.port.out.TokenService;
import de.vantrex.skysens.backend.auth.domain.Challenge;
import de.vantrex.skysens.backend.auth.domain.MojangProfile;
import de.vantrex.skysens.backend.auth.domain.Usernames;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.common.ratelimit.ClientAddresses;
import de.vantrex.skysens.backend.common.ratelimit.RateLimiter;
import de.vantrex.skysens.backend.player.application.port.in.RecordPlayerUseCase;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ChallengeResponse;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The login flow of {@code docs/architecture/bi.md#auth}: challenge, Mojang {@code hasJoined} check, token. No
 * Minecraft access token is ever accepted or stored; the client only proves it called {@code joinServer}.
 */
@Service
public class AuthService implements LoginUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(AuthService.class);

    private final Clock clock;
    private final AuthProperties properties;
    private final String origin;
    private final ChallengeStore challenges;
    private final SessionServer sessionServer;
    private final TokenService tokens;
    private final RecordPlayerUseCase players;
    private final RateLimiter rateLimiter;

    AuthService(Clock clock, AuthProperties properties, ChallengeStore challenges, SessionServer sessionServer,
            TokenService tokens, RecordPlayerUseCase players) {
        this.clock = clock;
        this.properties = properties;
        this.origin = JoinHash.normaliseOrigin(properties.publicOrigin());
        this.challenges = challenges;
        this.sessionServer = sessionServer;
        this.tokens = tokens;
        this.players = players;
        this.rateLimiter = new RateLimiter(clock, properties.rateLimit().window());
    }

    @Override
    public ChallengeResponse challenge(String username, String clientIp) {
        rateLimiter.acquire("challenge:ip:" + ClientAddresses.rateLimitKey(clientIp), properties.rateLimit().perIp());
        Usernames.requireValid(username);
        // Deliberately no per-username limit (here or on verify): it would let anyone lock a player out by failing
        // logins in their name. The single-use 128-bit nonce can't be guessed, and Mojang load is bounded per IP.
        Challenge challenge = challenges.create(username);
        return new ChallengeResponse(challenge.id(), challenge.nonce(), challenge.expiresAt().toEpochMilli());
    }

    @Override
    public TokenResponse verify(String challengeId, String clientIp) {
        rateLimiter.acquire("verify:ip:" + ClientAddresses.rateLimitKey(clientIp), properties.rateLimit().perIp());
        Challenge challenge = challenges.take(challengeId).orElseThrow(() -> new ApiException(
                ApiException.Status.UNAUTHORIZED, ApiErrorCodes.CHALLENGE_INVALID,
                "Challenge unknown, expired or already used; request a new one"));
        MojangProfile profile;
        try {
            Optional<MojangProfile> joined =
                    sessionServer.hasJoined(challenge.username(), JoinHash.of(origin, challenge.nonce()));
            if (joined.isEmpty()) {
                throw new ApiException(ApiException.Status.UNAUTHORIZED, ApiErrorCodes.NOT_JOINED,
                        "Mojang did not confirm the join; request a new challenge");
            }
            profile = joined.get();
        } catch (SessionServerException e) {
            LOG.warn("Session server check failed: {}", e.getMessage());
            throw new ApiException(ApiException.Status.BAD_GATEWAY, ApiErrorCodes.SESSION_SERVER_UNAVAILABLE,
                    "Mojang session server unavailable, try again later");
        }
        return login(profile.uuid(), profile.name());
    }

    /**
     * Only reachable when {@code skysens.auth.dev-login=true} and from loopback, see the auth web adapter's
     * {@code DevLoginController}.
     */
    @Override
    public TokenResponse devLogin(String username, String clientIp) {
        rateLimiter.acquire("dev:ip:" + ClientAddresses.rateLimitKey(clientIp), properties.rateLimit().perIp());
        Usernames.requireValid(username);
        return login(Usernames.offlineUuid(username), username);
    }

    private TokenResponse login(UUID uuid, String name) {
        players.recordSeen(uuid, name, clock.instant());
        TokenService.IssuedToken token = tokens.issue(uuid, name);
        LOG.info("Player {} ({}) logged in", name, uuid);
        return new TokenResponse(token.token(), token.expiresAt().toEpochMilli(), uuid.toString(), name);
    }

    /** Drops expired challenges and rate-limit windows. */
    @Scheduled(fixedDelayString = "PT1M")
    void purgeExpired() {
        challenges.purgeExpired();
        rateLimiter.purgeExpired();
    }
}
