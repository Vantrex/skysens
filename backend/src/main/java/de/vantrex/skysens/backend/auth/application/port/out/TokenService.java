package de.vantrex.skysens.backend.auth.application.port.out;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Issues and checks the backend's own bearer tokens. */
public interface TokenService {

    /** A signed token and when it expires. */
    record IssuedToken(String token, Instant expiresAt) {
    }

    IssuedToken issue(UUID playerUuid, String playerName);

    /** Returns the player if the token is a valid, unexpired token issued by this backend. */
    Optional<AuthenticatedPlayer> verify(String token);
}
