package de.vantrex.skysens.backend.auth.adapter.out.jwt;

import de.vantrex.skysens.backend.auth.application.port.out.TokenService;
import de.vantrex.skysens.backend.auth.application.service.AuthProperties;
import java.time.Clock;

/** Lets tests of other auth packages use the real token service. */
public final class JwtTestTokens {

    private JwtTestTokens() {
    }

    public static TokenService create(Clock clock, AuthProperties properties) {
        return new JwtTokenService(clock, properties);
    }
}
