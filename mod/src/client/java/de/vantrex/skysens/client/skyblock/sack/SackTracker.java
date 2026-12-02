package de.vantrex.skysens.client.skyblock.sack;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.event.SackItemsAddedEvent;
import de.vantrex.skysens.client.skyblock.event.SackItemsRemovedEvent;
import de.vantrex.skysens.client.skyblock.event.SackSummaryEvent;
import lombok.Getter;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Turns Hypixel's sack messages into {@link SackSummaryEvent}, {@link SackItemsAddedEvent} and
 * {@link SackItemsRemovedEvent}, see
 * {@link SackMessage}. Reads the message as Hypixel sent it, before other mods rewrite it (Skyblocker adds prices to
 * its hover). Only on SkyBlock, and only if Hypixel's sack notifications are on. Client thread.
 */
public final class SackTracker implements RawGameMessageListeningFeature {

    @Getter
    private static final SackTracker instance = new SackTracker();

    private SackTracker() {
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock() || !SackMessage.isSackMessage(message)) {
            return;
        }
        final long windowMs = SackMessage.windowMs(message);
        final List<SackItem> added = SackMessage.added(message);
        final List<SackItem> removed = SackMessage.removed(message);
        if (!added.isEmpty()) {
            EventListenerRegistry.REGISTRY.fireEvent(new SackItemsAddedEvent(List.copyOf(added), windowMs));
        }
        if (!removed.isEmpty()) {
            EventListenerRegistry.REGISTRY.fireEvent(new SackItemsRemovedEvent(List.copyOf(removed), windowMs));
        }
        // last: the drop pipeline behind it does the most work, the per-direction listeners must not depend on it
        if (!added.isEmpty() || !removed.isEmpty()) {
            EventListenerRegistry.REGISTRY.fireEvent(new SackSummaryEvent(List.copyOf(added), List.copyOf(removed), windowMs));
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
