package de.vantrex.skysens.backend.event.application.port.in;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import java.util.UUID;

/** Deletes a player's events. */
public interface DeleteEventsUseCase {

    /**
     * Deletes the player's events of the filter. For one profile this includes the events without a profile that
     * belong to it (in a session, the profile before them, or at the start of the session the first profile that
     * follows; the attribution of the coverage calculation). Call inside the caller's transaction.
     *
     * @return the number of deleted events
     */
    long delete(UUID player, ProfileFilter filter);
}
