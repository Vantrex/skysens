package de.vantrex.skysens.backend.auth.application.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code skysens.auth.*} settings. See {@code docs/architecture/bi.md#auth} and the backend section of
 * {@code docs/testing.md} for how to set them.
 *
 * @param publicOrigin         the origin the mod is configured with (scheme, host, port), e.g.
 *                             {@code https://bi.example.com}; part of the Mojang {@code serverId} and the token issuer
 * @param jwtSecret            HS256 secret for the backend's tokens, at least 32 bytes (UTF-8). Never commit it
 * @param generateDevSecret    if {@code jwtSecret} is empty, generate a random one at startup instead of failing
 *                             (local profile only), saved to {@code devSecretFile} so tokens survive a restart
 * @param devSecretFile       file the generated dev secret is saved to and reused from (relative to the working
 *                             directory, i.e. {@code backend/data/jwt-secret} for bootRun)
 * @param tokenTtl             lifetime of an issued token
 * @param sessionMaxAge        how long after the Mojang login a token may still be renewed without Mojang
 *                             ({@code POST /auth/refresh}); after that the client logs in with Mojang again
 * @param challengeTtl         how long a challenge can be verified
 * @param maxPendingChallenges upper bound of challenges held in memory
 * @param devLogin             enables {@code POST /api/v1/auth/dev} (loopback only). Only the local profile sets it
 * @param sessionServerUrl     Mojang session server base URL
 * @param sessionServerTimeout connect and read timeout for the session server
 * @param requireHttpsOrigin   refuse to start unless {@code publicOrigin} is https (set in the prod profile)
 * @param rateLimit            per-IP request limits of the auth endpoints (IPv6 counted per /64)
 */
@ConfigurationProperties("skysens.auth")
public record AuthProperties(
        String publicOrigin,
        String jwtSecret,
        @DefaultValue("false") boolean generateDevSecret,
        @DefaultValue("./data/jwt-secret") String devSecretFile,
        @DefaultValue("1h") Duration tokenTtl,
        @DefaultValue("24h") Duration sessionMaxAge,
        @DefaultValue("30s") Duration challengeTtl,
        @DefaultValue("10000") int maxPendingChallenges,
        @DefaultValue("false") boolean devLogin,
        @DefaultValue("https://sessionserver.mojang.com") String sessionServerUrl,
        @DefaultValue("5s") Duration sessionServerTimeout,
        @DefaultValue("false") boolean requireHttpsOrigin,
        @DefaultValue RateLimit rateLimit) {

    /**
     * @param window length of one rate-limit window
     * @param perIp  requests per window and client IP (IPv6: per /64 prefix), per endpoint
     */
    public record RateLimit(
            @DefaultValue("1m") Duration window,
            @DefaultValue("20") int perIp) {
    }
}
