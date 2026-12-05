package de.vantrex.skysens.backend.auth.application.service;

import de.vantrex.skysens.backend.auth.application.port.in.RenewTokenUseCase;
import de.vantrex.skysens.backend.auth.application.port.out.TokenService;
import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.auth.domain.LoginSession;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.common.ratelimit.ClientAddresses;
import de.vantrex.skysens.backend.common.ratelimit.RateLimiter;
import de.vantrex.skysens.backend.player.application.port.in.RecordPlayerUseCase;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Renews a valid token without Mojang ({@code docs/architecture/bi.md#auth}). The new token keeps the session's
 * login time, so the chain of renewals ends {@code skysens.auth.session-max-age} after the last Mojang login. No
 * Minecraft token is involved: the only input is the backend's own token.
 */
@Service
public class TokenRenewalService implements RenewTokenUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(TokenRenewalService.class);

    private final Clock clock;
    private final AuthProperties properties;
    private final TokenService tokens;
    private final RecordPlayerUseCase players;
    private final RateLimiter rateLimiter;

    TokenRenewalService(Clock clock, AuthProperties properties, TokenService tokens, RecordPlayerUseCase players) {
        this.clock = clock;
        this.properties = properties;
        this.tokens = tokens;
        this.players = players;
        this.rateLimiter = new RateLimiter(clock, properties.rateLimit().window());
    }

    @Override
    public TokenResponse renew(String token, String clientIp) {
        rateLimiter.acquire("refresh:ip:" + ClientAddresses.rateLimitKey(clientIp), properties.rateLimit().perIp());
        LoginSession session = tokens.verifySession(token).orElseThrow(() -> new ApiException(
                ApiException.Status.UNAUTHORIZED, ApiErrorCodes.UNAUTHORIZED, "Missing, invalid or expired token"));
        Instant now = clock.instant();
        if (!session.renewableAt(now, properties.sessionMaxAge())) {
            throw new ApiException(ApiException.Status.UNAUTHORIZED, ApiErrorCodes.SESSION_EXPIRED,
                    "Login session too old to renew; log in again");
        }
        AuthenticatedPlayer player = session.player();
        players.recordSeen(player.uuid(), player.name(), now);
        TokenService.IssuedToken renewed = tokens.issue(player.uuid(), player.name(), session.loginAt());
        LOG.debug("Renewed the token of {} ({})", player.name(), player.uuid());
        return new TokenResponse(renewed.token(), renewed.expiresAt().toEpochMilli(), player.uuid().toString(),
                player.name());
    }

    /** Drops expired rate-limit windows. */
    @Scheduled(fixedDelayString = "PT1M")
    void purgeExpired() {
        rateLimiter.purgeExpired();
    }
}
