package de.vantrex.skysens.backend.auth.adapter.out.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.auth.application.service.AuthProperties;
import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JwtTokenServiceTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-02T12:00:00Z"));

    private static AuthProperties properties(String secret, boolean generate) {
        return properties("http://localhost:8080", secret, generate, false);
    }

    private static AuthProperties properties(String origin, String secret, boolean generate, boolean requireHttps) {
        return new AuthProperties(origin, secret, generate, "build/tmp/test-jwt-secret", Duration.ofHours(1),
                Duration.ofHours(24), Duration.ofSeconds(30), 100, false, "https://sessionserver.mojang.com",
                Duration.ofSeconds(5), requireHttps,
                new AuthProperties.RateLimit(Duration.ofMinutes(1), 20));
    }

    private static AuthProperties devProperties(Path file) {
        return new AuthProperties("http://localhost:8080", "", true, file.toString(), Duration.ofHours(1),
                Duration.ofHours(24), Duration.ofSeconds(30), 100, false, "https://sessionserver.mojang.com",
                Duration.ofSeconds(5), false,
                new AuthProperties.RateLimit(Duration.ofMinutes(1), 20));
    }

    @Test
    void httpOriginIsRefusedWhenHttpsIsRequired() {
        String secret = "0123456789abcdef0123456789abcdef";
        assertThatThrownBy(() -> new JwtTokenService(clock, properties("http://bi.example.com", secret, false, true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("https");
        new JwtTokenService(clock, properties("https://bi.example.com", secret, false, true));
        new JwtTokenService(clock, properties("http://localhost:8080", secret, false, false));
    }

    @Test
    void missingSecretFailsUnlessGenerationIsAllowed() {
        assertThatThrownBy(() -> new JwtTokenService(clock, properties("", false))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtTokenService(clock, properties(null, false))).isInstanceOf(IllegalStateException.class);
        JwtTokenService generated = new JwtTokenService(clock, properties("", true));
        UUID uuid = UUID.randomUUID();
        assertThat(generated.verify(generated.issue(uuid, "Dev").token())).contains(new AuthenticatedPlayer(uuid, "Dev"));
    }

    @Test
    void shortSecretFails() {
        assertThatThrownBy(() -> new JwtTokenService(clock, properties("too-short", false)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void generatedSecretsDifferPerDataDirectory(@TempDir Path dir) {
        JwtTokenService a = new JwtTokenService(clock, devProperties(dir.resolve("a").resolve("jwt-secret")));
        JwtTokenService b = new JwtTokenService(clock, devProperties(dir.resolve("b").resolve("jwt-secret")));
        assertThat(b.verify(a.issue(UUID.randomUUID(), "Dev").token())).isEmpty();
    }

    @Test
    void tokenExpiresAfterTtl() {
        JwtTokenService service = new JwtTokenService(clock, properties("0123456789abcdef0123456789abcdef", false));
        UUID uuid = UUID.randomUUID();
        JwtTokenService.IssuedToken token = service.issue(uuid, "Steve");
        assertThat(token.expiresAt()).isEqualTo(Instant.parse("2026-12-02T13:00:00Z"));
        clock.advance(Duration.ofMinutes(59));
        assertThat(service.verify(token.token())).contains(new AuthenticatedPlayer(uuid, "Steve"));
        clock.advance(Duration.ofMinutes(1));
        assertThat(service.verify(token.token())).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        JwtTokenService service = new JwtTokenService(clock, properties("0123456789abcdef0123456789abcdef", false));
        assertThat(service.verify(null)).isEmpty();
        assertThat(service.verify("")).isEmpty();
        assertThat(service.verify("a.b.c")).isEmpty();
        String token = service.issue(UUID.randomUUID(), "Steve").token();
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("A") ? "BB" : "AA");
        assertThat(service.verify(tampered)).isEmpty();
    }

    @Test
    void devSecretIsGeneratedOnceAndReused(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("data").resolve("jwt-secret");
        byte[] first = JwtTokenService.devSecret(file);
        assertThat(file).exists();
        assertThat(first.length).isGreaterThanOrEqualTo(JwtTokenService.MIN_SECRET_BYTES);
        assertThat(JwtTokenService.devSecret(file)).isEqualTo(first);

        // A token from one "start" is valid after the next one.
        AuthProperties props = devProperties(file);
        UUID uuid = UUID.randomUUID();
        String token = new JwtTokenService(clock, props).issue(uuid, "Dev").token();
        assertThat(new JwtTokenService(clock, props).verify(token)).contains(new AuthenticatedPlayer(uuid, "Dev"));

        // Deleting it (the data dir) resets the secret.
        Files.delete(file);
        assertThat(JwtTokenService.devSecret(file)).isNotEqualTo(first);
    }

    @Test
    void shortDevSecretFileIsReplaced(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("jwt-secret");
        Files.writeString(file, "short");
        assertThat(JwtTokenService.devSecret(file).length).isGreaterThanOrEqualTo(JwtTokenService.MIN_SECRET_BYTES);
    }
}
