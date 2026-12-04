package de.vantrex.skysens.backend.event.application.service;

import de.vantrex.skysens.backend.event.application.port.in.DeleteEventsUseCase;
import de.vantrex.skysens.backend.event.application.port.out.EventRepository;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes a player's events (part of {@code DELETE /me/data}). */
@Service
public class EventDeletionService implements DeleteEventsUseCase {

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
}
