package de.vantrex.skysens.backend.event.application.service;

import de.vantrex.skysens.backend.event.application.port.in.DeleteEventsUseCase;
import de.vantrex.skysens.backend.event.application.port.in.PruneEventsUseCase;
import de.vantrex.skysens.backend.event.application.port.out.EventRepository;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes a player's events (part of {@code DELETE /me/data}) and prunes events by age. */
@Service
public class EventDeletionService implements DeleteEventsUseCase, PruneEventsUseCase {

    /** Events per prune statement. */
    static final int PRUNE_CHUNK = 10_000;

    private final EventRepository events;

    EventDeletionService(EventRepository events) {
        this.events = events;
    }

    @Override
    @Transactional
    public long delete(UUID player, ProfileFilter filter) {
        long deleted = 0;
        if (filter instanceof ProfileFilter.Id id) {
            // Before the profile's own events are gone: they tell which events without a profile belong to it.
            deleted += events.deleteProfilelessOf(player, id.profileId());
        }
        return deleted + events.delete(player, filter);
    }

    /** Not transactional: every chunk commits on its own. */
    @Override
    public long deleteOlderThan(Collection<String> types, Instant cutoff) {
        if (types.isEmpty()) {
            return 0;
        }
        for (String type : types) {
            if (!EventValidator.isValidType(type)) {
                throw new IllegalArgumentException("not a valid event type: " + type);
            }
        }
        long deleted = 0;
        int chunk;
        do {
            chunk = events.deleteOlderThan(types, cutoff, PRUNE_CHUNK);
            deleted += chunk;
        } while (chunk >= PRUNE_CHUNK);
        return deleted;
    }
}
