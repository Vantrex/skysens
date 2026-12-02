package de.vantrex.skysens.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TokenServiceTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-02T12:00:00Z"));

    private static AuthProperties properties(String secret, boolean generate) {
        return properties("http://localhost:8080", secret, generate, false);
    }

    private static AuthProperties properties(String origin, String secret, boolean generate, boolean requireHttps) {
        return new AuthProperties(origin, secret, generate, Duration.ofHours(1), Duration.ofSeconds(30),
                100, false, "https://sessionserver.mojang.com", Duration.ofSeconds(5), requireHttps,
                new AuthProperties.RateLimit(Duration.ofMinutes(1), 20));
    }

    @Test
    void httpOriginIsRefusedWhenHttpsIsRequired() {
        String secret = "0123456789abcdef0123456789abcdef";
        assertThatThrownBy(() -> new TokenService(clock, properties("http://bi.example.com", secret, false, true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("https");
        new TokenService(clock, properties("https://bi.example.com", secret, false, true));
        new TokenService(clock, properties("http://localhost:8080", secret, false, false));
    }

    @Test
    void missingSecretFailsUnlessGenerationIsAllowed() {
        assertThatThrownBy(() -> new TokenService(clock, properties("", false))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TokenService(clock, properties(null, false))).isInstanceOf(IllegalStateException.class);
        TokenService generated = new TokenService(clock, properties("", true));
        UUID uuid = UUID.randomUUID();
        assertThat(generated.verify(generated.issue(uuid, "Dev").token())).contains(new AuthenticatedPlayer(uuid, "Dev"));
    }

    @Test
    void shortSecretFails() {
        assertThatThrownBy(() -> new TokenService(clock, properties("too-short", false)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void generatedSecretsDiffer() {
        TokenService a = new TokenService(clock, properties("", true));
        TokenService b = new TokenService(clock, properties("", true));
        assertThat(b.verify(a.issue(UUID.randomUUID(), "Dev").token())).isEmpty();
    }

    @Test
    void tokenExpiresAfterTtl() {
        TokenService service = new TokenService(clock, properties("0123456789abcdef0123456789abcdef", false));
        UUID uuid = UUID.randomUUID();
        TokenService.IssuedToken token = service.issue(uuid, "Steve");
        assertThat(token.expiresAt()).isEqualTo(Instant.parse("2026-12-02T13:00:00Z"));
        clock.advance(Duration.ofMinutes(59));
        assertThat(service.verify(token.token())).contains(new AuthenticatedPlayer(uuid, "Steve"));
        clock.advance(Duration.ofMinutes(1));
        assertThat(service.verify(token.token())).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        TokenService service = new TokenService(clock, properties("0123456789abcdef0123456789abcdef", false));
        assertThat(service.verify(null)).isEmpty();
        assertThat(service.verify("")).isEmpty();
        assertThat(service.verify("a.b.c")).isEmpty();
        String token = service.issue(UUID.randomUUID(), "Steve").token();
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("A") ? "BB" : "AA");
        assertThat(service.verify(tampered)).isEmpty();
    }
}
