package de.vantrex.skysens.client.skyblock.player;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.event.PlayerDeathEvent;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * Fires {@link PlayerDeathEvent} for the player's own death message outside a dungeon, see {@link DeathLineParser}.
 * Reads the raw message so another mod hiding or rewriting the line doesn't hide the death. Always active; read-only.
 */
public final class PlayerDeathTracker implements RawGameMessageListeningFeature {

    @Getter
    private static final PlayerDeathTracker instance = new PlayerDeathTracker();

    private PlayerDeathTracker() {
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text == null) {
            return;
        }
        final String cause = DeathLineParser.parseCause(text);
        if (cause != null) {
            EventListenerRegistry.REGISTRY.fireEvent(new PlayerDeathEvent(cause));
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }
}
