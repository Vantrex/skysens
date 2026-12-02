package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import de.vantrex.skysens.client.skyblock.drop.ChatDrop;
import de.vantrex.skysens.client.skyblock.drop.ItemDrop;
import lombok.Data;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Fired by {@code DropService} once per drop message: one chat drop line ("RARE DROP! ...", "PET DROP! ...",
 * "COMPACT! You found ...") or one "[Sacks]" summary with its new drops. Every physical drop is in exactly one of these
 * events (chat drops win over their sack entry, compaction inside sacks is never a drop), so trackers and recorders
 * listen here instead of reading chat or sack messages themselves. Never empty. Client thread.
 */
@Data
public final class ItemDropEvent implements SkysensEvent {

    private final @NotNull List<ItemDrop> drops;
    /**
     * When the drops happened: 0 for a chat line (just now), for a sack summary the time it sums up ("(Last 12s.)"),
     * ending now. A tracker attributes a drop to its activity if the activity ran in that window.
     */
    private final long windowMs;
    /** What the player was doing when the message came, {@code ProfitService.detectActivity()}: "Slayer", the island, ... */
    private final @NotNull String activity;
    /** The parsed chat line, null for a sack summary. */
    private final @Nullable ChatDrop chat;

}
