package de.vantrex.skysens.backend.networth.application.port.in;

import java.util.List;
import java.util.UUID;

/**
 * Projects newly inserted {@code networth.item} and {@code networth.reading} events into the current item set and its
 * sync state. Called by the event ingest inside its transaction, in batch order.
 */
public interface ApplyNetworthEventsUseCase {

    /**
     * Applies the events of {@code player}. Never throws because of an event: an event that can't be applied leaves
     * the stored event as it is, marks the profile's item set out of sync (the next full list repairs it) and is
     * logged at most once per player and hour. Other types are ignored.
     */
    void apply(UUID player, List<NetworthEventInput> events);
}
