package de.vantrex.skysens.backend.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Issues and checks the backend's own tokens: JWT, HS256, {@code sub} = player UUID, {@code name}, {@code iss} =
 * public origin, {@code exp} = {@code skysens.auth.token-ttl} (1 hour). The secret comes from
 * {@code skysens.auth.jwt-secret}; it is never logged.
 */
@Component
public class TokenService {

    private static final Logger LOG = LoggerFactory.getLogger(TokenService.class);
    /** HS256 needs a key of at least 256 bits. */
    static final int MIN_SECRET_BYTES = 32;

    private final Clock clock;
    private final AuthProperties properties;
    private final String issuer;
    private final MACSigner signer;
    private final JWSVerifier verifier;

    TokenService(Clock clock, AuthProperties properties) {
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
            LOG.warn("No skysens.auth.jwt-secret set, generated a random one. Tokens become invalid on restart.");
            byte[] generated = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(generated);
            return generated;
        }
        byte[] bytes = configured.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("skysens.auth.jwt-secret must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        return bytes;
    }

    /** A signed token and when it expires. */
    public record IssuedToken(String token, Instant expiresAt) {
    }

    public IssuedToken issue(UUID playerUuid, String playerName) {
        Instant now = clock.instant();
        // JWT times have second precision; truncate so expiresAt matches the exp claim exactly.
        Instant expiresAt = now.plus(properties.tokenTtl()).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(playerUuid.toString())
                .claim("name", playerName)
                .issuer(issuer)
                .issueTime(Date.from(now))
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

    /** Returns the player if the token is a valid, unexpired HS256 token issued by this backend. */
    public Optional<AuthenticatedPlayer> verify(String token) {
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
            return Optional.of(new AuthenticatedPlayer(UUID.fromString(claims.getSubject()), name));
        } catch (ParseException | JOSEException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
