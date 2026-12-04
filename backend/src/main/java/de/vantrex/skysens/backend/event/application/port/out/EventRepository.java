package de.vantrex.skysens.backend.event.application.port.out;

import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import java.util.UUID;

/** Writes to the {@code event} table. Reads are the query feature's. */
public interface EventRepository {

    /** Inserts the event unless {@code (player_uuid, event_id)} exists. Returns whether it was inserted. */
    boolean insertIfAbsent(EventRecord event);

    /** Deletes the player's events of the profile filter. Returns the count. */
    int delete(UUID player, ProfileFilter filter);

    /**
     * Deletes the player's events without a profile that belong to {@code profileId} (see
     * {@link de.vantrex.skysens.backend.event.application.port.in.DeleteEventsUseCase#delete}). Call it before deleting
     * the profile's own events, which it reads. Returns the count.
     */
    int deleteProfilelessOf(UUID player, UUID profileId);
}
