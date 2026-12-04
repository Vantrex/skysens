package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

/**
 * Fired by {@code SkillXpTracker} for each new skill XP gain shown on the action bar ("+10.5 Farming (1,234/5,000)"),
 * once per gain (T014). {@code skill} is the id (`FARMING`), {@code amount} the XP gained. Format unverified in game.
 */
@Data
public final class SkillXpEvent implements SkysensEvent {

    private final @NotNull String skill;
    private final double amount;

}
