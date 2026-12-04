package de.vantrex.skysens.backend.progress.application.port.in;

import java.util.UUID;

/** Part of {@code DELETE /me/data}: forgets what was fetched from Hypixel for the player. */
public interface DeleteSkyblockProgressUseCase {

    /** Deletes the player's stored fetch; a fetch running right now is not stored. */
    void delete(UUID player);
}
