package de.vantrex.skysens.backend.auth.domain;

import java.time.Instant;

/** A pending login challenge, bound to the username it was requested for. */
public record Challenge(String id, String username, String nonce, Instant expiresAt) {

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
