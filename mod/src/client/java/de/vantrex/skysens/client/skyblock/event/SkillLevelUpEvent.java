package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

/**
 * Fired by {@code SkillXpTracker} when the "SKILL LEVEL UP" chat line appears (T014). {@code skill} is the id
 * (`FARMING`). Format unverified in game.
 */
@Data
public final class SkillLevelUpEvent implements SkysensEvent {

    private final @NotNull String skill;
    private final int newLevel;

}
