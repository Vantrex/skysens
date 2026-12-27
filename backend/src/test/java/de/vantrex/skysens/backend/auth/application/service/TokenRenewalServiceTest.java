package de.vantrex.skysens.backend.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.auth.adapter.out.jwt.JwtTestTokens;
import de.vantrex.skysens.backend.auth.application.port.out.TokenService;
import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.auth.domain.LoginSession;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.player.application.port.in.RecordPlayerUseCase;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** {@code POST /auth/refresh} rules with the real JWT service: valid, expired, too old, forged, other origin. */
class TokenRenewalServiceTest {

    private static final String ORIGIN = "http://localhost:8080";
    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final String IP = "10.5.0.1";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-05T12:00:00Z"));
    private final AuthProperties properties = new AuthProperties(ORIGIN, SECRET, false, "build/tmp/test-jwt-secret",
            Duration.ofHours(1), Duration.ofHours(24), Duration.ofSeconds(30), 100, false,
            "https://sessionserver.mojang.com", Duration.ofSeconds(5), false,
            new AuthProperties.RateLimit(Duration.ofMinutes(1), 20));
    private final TokenService tokens = JwtTestTokens.create(clock, properties);
    private final RecordPlayerUseCase players = mock(RecordPlayerUseCase.class);
    private final TokenRenewalService renewal = new TokenRenewalService(clock, properties, tokens, players);
    private final UUID uuid = UUID.randomUUID();

    @Test
    void validTokenIsRenewedForTheSamePlayerAndKeepsTheLoginTime() {
        Instant loginAt = clock.instant();
        String first = tokens.issue(uuid, "Steve").token();
        clock.advance(Duration.ofMinutes(50));

        TokenResponse renewed = renewal.renew(first, IP);

        assertThat(renewed.playerUuid()).isEqualTo(uuid.toString());
        assertThat(renewed.playerName()).isEqualTo("Steve");
        assertThat(renewed.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(1)).toEpochMilli());
        LoginSession session = tokens.verifySession(renewed.token()).orElseThrow();
        assertThat(session.player()).isEqualTo(new AuthenticatedPlayer(uuid, "Steve"));
        assertThat(session.loginAt()).isEqualTo(loginAt);
        verify(players).recordSeen(uuid, "Steve", clock.instant());

        // the renewed token can be renewed again, still counting from the first login
        clock.advance(Duration.ofMinutes(50));
        TokenResponse again = renewal.renew(renewed.token(), IP);
        assertThat(tokens.verifySession(again.token()).orElseThrow().loginAt()).isEqualTo(loginAt);
    }

    @Test
    void expiredTokenIsRefused() {
        String token = tokens.issue(uuid, "Sleepy").token();
        clock.advance(Duration.ofHours(1));
        assertRefused(token, ApiErrorCodes.UNAUTHORIZED);
    }

    @Test
    void sessionOlderThanMaxAgeIsRefused() {
        Instant loginAt = clock.instant();
        // a chain of renewals up to just before 24 h works ...
        String token = tokens.issue(uuid, "Marathon").token();
        for (int i = 0; i < 23; i++) {
            clock.advance(Duration.ofMinutes(59));
            token = renewal.renew(token, "10.6.0." + i).token();
        }
        clock.advance(Duration.ofMinutes(59)); // 23 h 36 min after the login
        token = renewal.renew(token, IP).token();
        // ... and ends 24 h after the Mojang login, although the token itself is still valid
        clock.advance(Duration.ofMinutes(24));
        assertThat(Duration.between(loginAt, clock.instant())).isEqualTo(Duration.ofHours(24));
        assertThat(tokens.verify(token)).isPresent();
        assertRefused(token, ApiErrorCodes.SESSION_EXPIRED);
    }

    @Test
    void tokenSignedWithAnotherSecretIsRefused() throws Exception {
        SignedJWT foreign = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims(ORIGIN));
        foreign.sign(new MACSigner("another-secret-0123456789abcdef0123456789".getBytes(StandardCharsets.UTF_8)));
        assertRefused(foreign.serialize(), ApiErrorCodes.UNAUTHORIZED);
    }

    @Test
    void tokenOfAnotherOriginIsRefused() throws Exception {
        SignedJWT otherIssuer = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims("https://other.example.com"));
        otherIssuer.sign(new MACSigner(SECRET.getBytes(StandardCharsets.UTF_8)));
        assertRefused(otherIssuer.serialize(), ApiErrorCodes.UNAUTHORIZED);
    }

    @Test
    void missingOrGarbageTokenIsRefused() {
        assertRefused("", ApiErrorCodes.UNAUTHORIZED);
        assertRefused("a.b.c", ApiErrorCodes.UNAUTHORIZED);
    }

    @Test
    void tokenWithoutAuthTimeCountsFromItsIssueTime() throws Exception {
        // tokens issued before renewals existed have no auth_time
        JWTClaimsSet legacy = new JWTClaimsSet.Builder(claims(ORIGIN))
                .issueTime(Date.from(clock.instant())).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), legacy);
        jwt.sign(new MACSigner(SECRET.getBytes(StandardCharsets.UTF_8)));
        assertThat(tokens.verifySession(jwt.serialize()).orElseThrow().loginAt())
                .isEqualTo(clock.instant().truncatedTo(ChronoUnit.SECONDS));
        assertThat(renewal.renew(jwt.serialize(), IP).playerUuid()).isEqualTo(uuid.toString());
    }

    @Test
    void renewalIsRateLimitedPerIp() {
        String token = tokens.issue(uuid, "Spammer").token();
        for (int i = 0; i < 20; i++) {
            renewal.renew(token, IP);
        }
        assertThatThrownBy(() -> renewal.renew(token, IP))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ApiErrorCodes.RATE_LIMITED));
    }

    private JWTClaimsSet claims(String issuer) {
        return new JWTClaimsSet.Builder()
                .subject(uuid.toString()).claim("name", "Forger").issuer(issuer)
                .expirationTime(Date.from(clock.instant().plusSeconds(600))).build();
    }

    private void assertRefused(String token, String code) {
        assertThatThrownBy(() -> renewal.renew(token, IP))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(ApiException.Status.UNAUTHORIZED);
                    assertThat(e.code()).isEqualTo(code);
                });
        verify(players, never()).recordSeen(eq(uuid), eq("Forger"), any());
    }
}
