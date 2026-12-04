package de.vantrex.skysens.backend.auth.domain;

import java.util.UUID;

/**
 * The player a request's bearer token belongs to. Controllers under {@code /api/v1} (other than auth) declare a
 * parameter of this type to get the caller; the auth web adapter guarantees it is present.
 */
public record AuthenticatedPlayer(UUID uuid, String name) {
}
