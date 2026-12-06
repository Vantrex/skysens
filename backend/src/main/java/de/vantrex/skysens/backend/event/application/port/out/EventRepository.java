package de.vantrex.skysens.backend.event.application.port.out;

import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import java.time.Instant;
import java.util.Collection;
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

    /**
     * Deletes up to {@code limit} events of any player whose type is one of {@code types} (valid type names) and that
     * occurred before {@code cutoff}. Returns the count; less than {@code limit} means none are left.
     */
    int deleteOlderThan(Collection<String> types, Instant cutoff, int limit);
}
