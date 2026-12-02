package de.vantrex.skysens.backend.auth;

import java.time.Instant;

/** A pending login challenge, bound to the username it was requested for. */
record Challenge(String id, String username, String nonce, Instant expiresAt) {

    boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
