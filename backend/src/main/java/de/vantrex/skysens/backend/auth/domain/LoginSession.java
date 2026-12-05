package de.vantrex.skysens.backend.auth.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * What a valid backend token says: whose it is and when that player's login session began, i.e. when they last
 * proved their identity with Mojang (or the dev login). Renewing a token keeps {@code loginAt}, so a session can be
 * renewed without Mojang only until it is {@code maxAge} old.
 */
public record LoginSession(AuthenticatedPlayer player, Instant loginAt) {

    /** Whether the session may still be renewed at {@code now}. */
    public boolean renewableAt(Instant now, Duration maxAge) {
        return now.isBefore(loginAt.plus(maxAge));
    }
}
