package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

/**
 * Fired when the player's own death message appears outside a dungeon (T018). {@code cause} is the killer's name or
 * the phrase of the message ({@code fell into the void}). Format unverified in game, see {@code DeathLineParser}.
 */
@Data
public final class PlayerDeathEvent implements SkysensEvent {

    private final @NotNull String cause;

}
