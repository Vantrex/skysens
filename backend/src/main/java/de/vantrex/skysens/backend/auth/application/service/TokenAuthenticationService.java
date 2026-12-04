package de.vantrex.skysens.backend.auth.application.service;

import de.vantrex.skysens.backend.auth.application.port.in.AuthenticateUseCase;
import de.vantrex.skysens.backend.auth.application.port.out.TokenService;
import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Checks bearer tokens for the web adapter's filter. */
@Service
public class TokenAuthenticationService implements AuthenticateUseCase {

    private final TokenService tokens;

    TokenAuthenticationService(TokenService tokens) {
        this.tokens = tokens;
    }

    @Override
    public Optional<AuthenticatedPlayer> authenticate(String token) {
        return tokens.verify(token);
    }
}
