package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

/**
 * Fired by {@code EssenceTracker} when an essence balance in the tab list's Essence widget rose (T015).
 * {@code type} is the id (`WITHER`), {@code amount} the increase. Format unverified in game.
 */
@Data
public final class EssenceGainEvent implements SkysensEvent {

    private final @NotNull String type;
    private final long amount;

}
