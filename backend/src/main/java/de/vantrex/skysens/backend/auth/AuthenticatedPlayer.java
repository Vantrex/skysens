package de.vantrex.skysens.backend.auth;

import java.util.UUID;

/**
 * The player a request's bearer token belongs to. Controllers under {@code /api/v1} (other than auth) declare a
 * parameter of this type to get the caller; {@link BearerTokenFilter} guarantees it is present.
 */
public record AuthenticatedPlayer(UUID uuid, String name) {

    /** Request attribute under which {@link BearerTokenFilter} stores the player. */
    public static final String REQUEST_ATTRIBUTE = AuthenticatedPlayer.class.getName();
}
