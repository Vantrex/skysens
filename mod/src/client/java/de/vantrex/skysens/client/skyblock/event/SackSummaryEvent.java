package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import de.vantrex.skysens.client.skyblock.sack.SackItem;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Fired by {@code SackTracker} once per sack message ("[Sacks] +179 items, -5 items. (Last 12s.)") with both
 * directions at once, for code that has to look at additions and removals together (compaction inside sacks, see
 * {@code SackDropResolver}). One of the lists may be empty, never both. Fired after {@link SackItemsAddedEvent} and
 * {@link SackItemsRemovedEvent}.
 */
@Data
public final class SackSummaryEvent implements SkysensEvent {

    private final @NotNull List<SackItem> added;
    private final @NotNull List<SackItem> removed;
    /** The time the message sums up ("(Last 12s.)"), ending when it was received. */
    private final long windowMs;

}
