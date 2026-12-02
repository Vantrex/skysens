package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import de.vantrex.skysens.client.skyblock.reward.RewardBlock;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

/**
 * Fired by {@code RewardBlockService} once per finished reward block: a Crystal Hollows chest, a Crystal Nucleus loot
 * bundle, a corpse's loot or an accepted Garden visitor offer (T028). Its items are no {@link ItemDropEvent}s. Client
 * thread.
 */
@Data
public final class RewardBlockEvent implements SkysensEvent {

    private final @NotNull RewardBlock block;

}
