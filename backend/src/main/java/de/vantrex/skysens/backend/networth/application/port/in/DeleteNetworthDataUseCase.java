package de.vantrex.skysens.backend.networth.application.port.in;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import java.util.UUID;

/** Deletes a player's networth projection (part of {@code DELETE /me/data}). */
public interface DeleteNetworthDataUseCase {

    /** Deletes the player's item set and sync state of the filter ({@code unknown}: nothing, they always have a profile). */
    void delete(UUID player, ProfileFilter filter);
}
