package de.vantrex.skysens.backend.auth;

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
 *                             (local profile only; tokens then become invalid on restart)
 * @param tokenTtl             lifetime of an issued token
 * @param challengeTtl         how long a challenge can be verified
 * @param maxPendingChallenges upper bound of challenges held in memory
 * @param devLogin             enables {@code POST /api/v1/auth/dev} (loopback only). Only the local profile sets it
 * @param sessionServerUrl     Mojang session server base URL
 * @param sessionServerTimeout connect and read timeout for the session server
 * @param rateLimit            per-IP request limits and the per-username limit of failed verifies
 */
@ConfigurationProperties("skysens.auth")
public record AuthProperties(
        String publicOrigin,
        String jwtSecret,
        @DefaultValue("false") boolean generateDevSecret,
        @DefaultValue("1h") Duration tokenTtl,
        @DefaultValue("30s") Duration challengeTtl,
        @DefaultValue("10000") int maxPendingChallenges,
        @DefaultValue("false") boolean devLogin,
        @DefaultValue("https://sessionserver.mojang.com") String sessionServerUrl,
        @DefaultValue("5s") Duration sessionServerTimeout,
        @DefaultValue RateLimit rateLimit) {

    /**
     * @param window      length of one rate-limit window
     * @param perIp       requests per window and client IP, per endpoint
     * @param perUsername failed verifies (Mojang: not joined) per window and username; further verifies for that
     *                    username get 429 until the window ends. Challenge requests are limited per IP only
     */
    public record RateLimit(
            @DefaultValue("1m") Duration window,
            @DefaultValue("20") int perIp,
            @DefaultValue("5") int perUsername) {
    }
}
