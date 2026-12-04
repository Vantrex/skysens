package de.vantrex.skysens.backend.auth.application.port.in;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import java.util.Optional;

/** Checks a request's bearer token. */
public interface AuthenticateUseCase {

    /** The player if {@code token} is a valid, unexpired token issued by this backend. */
    Optional<AuthenticatedPlayer> authenticate(String token);
}
