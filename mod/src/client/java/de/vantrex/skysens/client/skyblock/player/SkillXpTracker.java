package de.vantrex.skysens.client.skyblock.player;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.event.SkillLevelUpEvent;
import de.vantrex.skysens.client.skyblock.event.SkillXpEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Fires {@link SkillXpEvent} for skill XP shown on the action bar and {@link SkillLevelUpEvent} for the level-up chat
 * line, see {@link SkillLineParser} (formats unverified in game). Hypixel resends the same action bar repeatedly, so
 * a gain only counts when its progress text differs from the last one seen for that skill. Reads the raw message;
 * always active; read-only.
 */
public final class SkillXpTracker implements RawGameMessageListeningFeature {

    @Getter
    private static final SkillXpTracker instance = new SkillXpTracker();

    private final Map<String, String> lastProgress = new HashMap<>();

    private SkillXpTracker() {
        final EventListenerRegistry registry = EventListenerRegistry.REGISTRY;
        registry.registerListener(event -> this.lastProgress.clear(), SkyblockJoinEvent.class);
        registry.registerListener(event -> this.lastProgress.clear(), SkyblockQuitEvent.class);
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (!SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text == null) {
            return;
        }
        if (overlay) {
            final SkillLineParser.XpGain gain = SkillLineParser.parseXpGain(text);
            if (gain != null && accept(gain)) {
                EventListenerRegistry.REGISTRY.fireEvent(new SkillXpEvent(gain.skill(), gain.amount()));
            }
            return;
        }
        final SkillLineParser.LevelUp levelUp = SkillLineParser.parseLevelUp(text);
        if (levelUp != null) {
            EventListenerRegistry.REGISTRY.fireEvent(new SkillLevelUpEvent(levelUp.skill(), levelUp.newLevel()));
        }
    }

    /** True for a new gain, false for the same action bar resent. */
    boolean accept(SkillLineParser.XpGain gain) {
        final String previous = this.lastProgress.put(gain.skill(), gain.progress() + "|" + gain.amount());
        return !(gain.progress() + "|" + gain.amount()).equals(previous);
    }

    @Override
    public boolean isActive() {
        return true;
    }
}
