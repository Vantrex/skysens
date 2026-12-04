package de.vantrex.skysens.backend.auth.application.port.out;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.auth.domain.LoginSession;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Issues and checks the backend's own bearer tokens. */
public interface TokenService {

    /** A signed token and when it expires. */
    record IssuedToken(String token, Instant expiresAt) {
    }

    /** A token for a new login session (the player just proved who they are), starting now. */
    IssuedToken issue(UUID playerUuid, String playerName);

    /** A token for an existing login session that began at {@code loginAt} (renewal). */
    IssuedToken issue(UUID playerUuid, String playerName, Instant loginAt);

    /** Returns the player if the token is a valid, unexpired token issued by this backend. */
    default Optional<AuthenticatedPlayer> verify(String token) {
        return verifySession(token).map(LoginSession::player);
    }

    /** Like {@link #verify}, with the time the token's login session began. */
    Optional<LoginSession> verifySession(String token);
}
