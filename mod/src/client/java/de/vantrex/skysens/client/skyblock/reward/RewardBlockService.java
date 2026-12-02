package de.vantrex.skysens.client.skyblock.reward;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.drop.DropService;
import de.vantrex.skysens.client.skyblock.event.RewardBlockEvent;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * Reads the reward blocks of mining chests, the Crystal Nucleus, corpses and Garden visitors from the raw chat hook
 * (before chat stacking mods merge lines) and fires one {@link RewardBlockEvent} per block (T028).
 * <p>
 * Reward blocks are not drops: their trackers value them as a whole (revenue minus cost) and record them themselves.
 * Their item rewards are registered with {@link DropService#expectInSacksInWindow}, so a "[Sacks]" summary covering
 * the block doesn't count them as new drops. Whether these items go into the sacks at all is not verified yet; the
 * window-bound memory never eats items mined later. Client thread, only on SkyBlock.
 */
public final class RewardBlockService implements RawGameMessageListeningFeature, AfterTickFeature {

    @Getter
    private static final RewardBlockService instance = new RewardBlockService();

    private final RewardBlockParser parser = new RewardBlockParser();

    private RewardBlockService() {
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
        final long now = System.currentTimeMillis();
        // Hypixel sends one line per message; split anyway in case a block ever comes as one message
        for (final String line : text.split("\n", -1)) {
            final RewardBlock block = this.parser.accept(line, now);
            if (block != null) {
                fire(block);
            }
        }
    }

    @Override
    public void afterTick() {
        final RewardBlock block = this.parser.poll(System.currentTimeMillis());
        if (block != null) {
            fire(block);
        }
    }

    private static void fire(RewardBlock block) {
        for (final RewardLine reward : block.rewards()) {
            if (reward instanceof RewardLine.Item item) {
                DropService.getInstance().expectInSacksInWindow(item.name(), item.amount());
            }
        }
        EventListenerRegistry.REGISTRY.fireEvent(new RewardBlockEvent(block));
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
