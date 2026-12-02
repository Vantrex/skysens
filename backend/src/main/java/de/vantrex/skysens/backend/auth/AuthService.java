package de.vantrex.skysens.backend.auth;

import de.vantrex.skysens.backend.player.PlayerRepository;
import de.vantrex.skysens.backend.web.ApiException;
import de.vantrex.skysens.backend.web.ClientAddresses;
import de.vantrex.skysens.backend.web.RateLimiter;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ChallengeResponse;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The login flow of {@code docs/architecture/bi.md#auth}: challenge, Mojang {@code hasJoined} check, token. No
 * Minecraft access token is ever accepted or stored; the client only proves it called {@code joinServer}.
 */
@Service
public class AuthService {

    private static final Logger LOG = LoggerFactory.getLogger(AuthService.class);

    private final Clock clock;
    private final AuthProperties properties;
    private final String origin;
    private final ChallengeStore challenges;
    private final MojangSessionClient sessionServer;
    private final TokenService tokens;
    private final PlayerRepository players;
    private final RateLimiter rateLimiter;

    AuthService(Clock clock, AuthProperties properties, ChallengeStore challenges, MojangSessionClient sessionServer,
            TokenService tokens, PlayerRepository players) {
        this.clock = clock;
        this.properties = properties;
        this.origin = JoinHash.normaliseOrigin(properties.publicOrigin());
        this.challenges = challenges;
        this.sessionServer = sessionServer;
        this.tokens = tokens;
        this.players = players;
        this.rateLimiter = new RateLimiter(clock, properties.rateLimit().window());
    }

    /** Step 1: a single-use challenge bound to {@code username}. */
    public ChallengeResponse challenge(String username, String clientIp) {
        rateLimiter.acquire("challenge:ip:" + ClientAddresses.rateLimitKey(clientIp), properties.rateLimit().perIp());
        Usernames.requireValid(username);
        // Deliberately no per-username limit (here or on verify): it would let anyone lock a player out by failing
        // logins in their name. The single-use 128-bit nonce can't be guessed, and Mojang load is bounded per IP.
        Challenge challenge = challenges.create(username);
        return new ChallengeResponse(challenge.id(), challenge.nonce(), challenge.expiresAt().toEpochMilli());
    }

    /**
     * Step 2, after the client called {@code joinServer} with {@code JoinHash.of(origin, nonce)}: asks Mojang whether
     * the challenge's username joined with that serverId. The challenge is consumed by this call either way.
     */
    public TokenResponse verify(String challengeId, String clientIp) {
        rateLimiter.acquire("verify:ip:" + ClientAddresses.rateLimitKey(clientIp), properties.rateLimit().perIp());
        Challenge challenge = challenges.take(challengeId).orElseThrow(() -> new ApiException(
                HttpStatus.UNAUTHORIZED, ApiErrorCodes.CHALLENGE_INVALID,
                "Challenge unknown, expired or already used; request a new one"));
        MojangProfile profile;
        try {
            Optional<MojangProfile> joined =
                    sessionServer.hasJoined(challenge.username(), JoinHash.of(origin, challenge.nonce()));
            if (joined.isEmpty()) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, ApiErrorCodes.NOT_JOINED,
                        "Mojang did not confirm the join; request a new challenge");
            }
            profile = joined.get();
        } catch (SessionServerException e) {
            LOG.warn("Session server check failed: {}", e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, ApiErrorCodes.SESSION_SERVER_UNAVAILABLE,
                    "Mojang session server unavailable, try again later");
        }
        return login(profile.uuid(), profile.name());
    }

    /**
     * Dev client login for an offline account: a token for the offline UUID of {@code username}. Only reachable when
     * {@code skysens.auth.dev-login=true} and from loopback, see {@link DevLoginController}.
     */
    public TokenResponse devLogin(String username, String clientIp) {
        rateLimiter.acquire("dev:ip:" + ClientAddresses.rateLimitKey(clientIp), properties.rateLimit().perIp());
        Usernames.requireValid(username);
        return login(Usernames.offlineUuid(username), username);
    }

    private TokenResponse login(UUID uuid, String name) {
        players.upsert(uuid, name, clock.instant());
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
