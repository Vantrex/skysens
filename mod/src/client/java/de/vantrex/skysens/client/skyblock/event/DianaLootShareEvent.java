package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import de.vantrex.skysens.client.skyblock.diana.MythologicalMob;
import lombok.Data;
import org.jetbrains.annotations.Nullable;

/**
 * Fired by {@code DianaTracker} when the player got a loot share for a rare mob someone else killed. {@code mob} is
 * known from the shard line ("You received 2 King Minos Shards for assisting X"), null when only the generic
 * "You received loot for assisting X!" line was seen (it names no mob).
 */
@Data
public final class DianaLootShareEvent implements SkysensEvent {

    private final @Nullable MythologicalMob mob;
    private final String assistedPlayer;
}
