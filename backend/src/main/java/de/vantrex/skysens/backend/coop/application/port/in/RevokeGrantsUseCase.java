package de.vantrex.skysens.backend.coop.application.port.in;

import java.util.UUID;

/** Deletes the grants an owner gave (part of deleting the owner's data). */
public interface RevokeGrantsUseCase {

    /** Deletes all grants the owner gave. */
    void revokeAll(UUID owner);

    /** Deletes the grants the owner gave for one profile. */
    void revoke(UUID owner, UUID profileId);
}
