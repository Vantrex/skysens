package de.vantrex.skysens.backend.auth.adapter.out.jwt;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import de.vantrex.skysens.backend.auth.application.port.out.TokenService;
import de.vantrex.skysens.backend.auth.application.service.AuthProperties;
import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.auth.domain.LoginSession;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Issues and checks the backend's own tokens: JWT, HS256, {@code sub} = player UUID, {@code name}, {@code iss} =
 * public origin, {@code iat}, {@code exp} = {@code iat} + {@code skysens.auth.token-ttl} (1 hour), {@code auth_time} =
 * when the login session began (the Mojang or dev login; kept by renewals). A token without {@code auth_time} (issued
 * before renewals existed) counts as a session that began at its {@code iat}. The secret comes from
 * {@code skysens.auth.jwt-secret}; it is never logged.
 */
@Component
public class JwtTokenService implements TokenService {

    private static final Logger LOG = LoggerFactory.getLogger(JwtTokenService.class);
    /** Claim: when the login session began, epoch seconds (the OpenID Connect claim of the same meaning). */
    static final String AUTH_TIME = "auth_time";
    /** HS256 needs a key of at least 256 bits. */
    static final int MIN_SECRET_BYTES = 32;

    private final Clock clock;
    private final AuthProperties properties;
    private final String issuer;
    private final MACSigner signer;
    private final JWSVerifier verifier;

    JwtTokenService(Clock clock, AuthProperties properties) {
        this.clock = clock;
        this.properties = properties;
        this.issuer = JoinHash.normaliseOrigin(properties.publicOrigin());
        if (properties.requireHttpsOrigin() && !issuer.startsWith("https://")) {
            // Tokens would travel in clear text.
            throw new IllegalStateException("skysens.auth.public-origin must be https in this profile, got " + issuer);
        }
        byte[] secret = secret(properties);
        try {
            this.signer = new MACSigner(secret);
            this.verifier = new MACVerifier(secret);
        } catch (JOSEException e) {
            throw new IllegalStateException("Invalid skysens.auth.jwt-secret", e);
        }
    }

    private static byte[] secret(AuthProperties properties) {
        String configured = properties.jwtSecret();
        if (configured == null || configured.isBlank()) {
            if (!properties.generateDevSecret()) {
                throw new IllegalStateException(
                        "skysens.auth.jwt-secret is not set (in prod: environment variable SKYSENS_JWT_SECRET)");
            }
            return devSecret(Path.of(properties.devSecretFile()));
        }
        byte[] bytes = configured.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("skysens.auth.jwt-secret must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        return bytes;
    }

    /**
     * Local profile only: the secret is generated once and kept in {@code file} (next to the local data), so
     * tokens survive a restart. Deleting the data directory resets both.
     */
    static byte[] devSecret(Path file) {
        try {
            if (Files.isRegularFile(file)) {
                String saved = Files.readString(file, StandardCharsets.UTF_8).strip();
                if (saved.getBytes(StandardCharsets.UTF_8).length >= MIN_SECRET_BYTES) {
                    return saved.getBytes(StandardCharsets.UTF_8);
                }
                LOG.warn("Dev JWT secret file {} is too short, generating a new one.", file);
            }
            byte[] random = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(random);
            String generated = Base64.getEncoder().withoutPadding().encodeToString(random);
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(file, generated + System.lineSeparator(), StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException | IOException e) {
                // Best effort (Windows has no POSIX permissions).
            }
            LOG.warn("No skysens.auth.jwt-secret set, generated one and saved it to {}.", file);
            return generated.getBytes(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read or write the dev JWT secret file " + file, e);
        }
    }

    @Override
    public IssuedToken issue(UUID playerUuid, String playerName) {
        return issue(playerUuid, playerName, clock.instant());
    }

    @Override
    public IssuedToken issue(UUID playerUuid, String playerName, Instant loginAt) {
        Instant now = clock.instant();
        // JWT times have second precision; truncate so expiresAt matches the exp claim exactly.
        Instant expiresAt = now.plus(properties.tokenTtl()).truncatedTo(ChronoUnit.SECONDS);
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(playerUuid.toString())
                .claim("name", playerName)
                .issuer(issuer)
                .issueTime(Date.from(now))
                .claim(AUTH_TIME, loginAt.getEpochSecond())
                .expirationTime(Date.from(expiresAt))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            jwt.sign(signer);
        } catch (JOSEException e) {
            throw new IllegalStateException("Could not sign token", e);
        }
        return new IssuedToken(jwt.serialize(), expiresAt);
    }

    /** Returns the session if the token is a valid, unexpired HS256 token issued by this backend. */
    @Override
    public Optional<LoginSession> verifySession(String token) {
        if (token == null || token.isEmpty()) {
            return Optional.empty();
        }
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            // Pin the algorithm: never let the token choose it.
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(verifier)) {
                return Optional.empty();
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            Date expiration = claims.getExpirationTime();
            if (expiration == null || !clock.instant().isBefore(expiration.toInstant())) {
                return Optional.empty();
            }
            if (!issuer.equals(claims.getIssuer())) {
                return Optional.empty();
            }
            String name = claims.getStringClaim("name");
            if (claims.getSubject() == null || name == null) {
                return Optional.empty();
            }
            Long authTime = claims.getLongClaim(AUTH_TIME);
            Date issued = claims.getIssueTime();
            Instant loginAt;
            if (authTime != null) {
                loginAt = Instant.ofEpochSecond(authTime);
            } else if (issued != null) {
                loginAt = issued.toInstant();
            } else {
                return Optional.empty();
            }
            return Optional.of(new LoginSession(new AuthenticatedPlayer(UUID.fromString(claims.getSubject()), name),
                    loginAt));
        } catch (ParseException | JOSEException | IllegalArgumentException | DateTimeException e) {
            return Optional.empty();
        }
    }
}
