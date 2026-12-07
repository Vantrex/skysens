package de.vantrex.skysens.backend.event.application.port.in;

import java.time.Instant;
import java.util.Collection;

/**
 * Deletes events by age. Raw events are kept indefinitely; the one documented exception is networth's item history
 * ({@code networth.item}, {@code networth.reading}: 90 days, see {@code docs/architecture/networth.md}).
 */
public interface PruneEventsUseCase {

    /**
     * Deletes every player's events of the exact {@code types} that occurred before {@code cutoff}, in chunks that
     * commit on their own (not in the caller's transaction), so a large backlog never holds one long lock.
     *
     * @return the number of deleted events
     */
    long deleteOlderThan(Collection<String> types, Instant cutoff);
}
