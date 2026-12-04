package de.vantrex.skysens.client.skyblock.player;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.skyblock.event.EssenceGainEvent;
import de.vantrex.skysens.client.skyblock.event.ProfileChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.util.TabListUtil;
import lombok.Getter;

import java.util.HashMap;
import java.util.Map;

/**
 * Fires {@link EssenceGainEvent} for each increase of an essence balance in the tab list's Essence widget
 * ({@link EssenceReadings}, format unverified in game). Like {@code PowderTracker}: the first reading after joining
 * or a profile change is a baseline, a decrease is spending. Without the widget nothing is recorded. Read-only,
 * always active.
 */
public final class EssenceTracker implements AfterTickFeature {

    @Getter
    private static final EssenceTracker instance = new EssenceTracker();

    private static final int READ_EVERY_TICKS = 20;

    private final Map<String, Long> last = new HashMap<>();
    private int ticks;

    private EssenceTracker() {
        EventListenerRegistry.REGISTRY.registerListener(event -> this.last.clear(), SkyblockJoinEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> this.last.clear(), ProfileChangeEvent.class);
    }

    @Override
    public void afterTick() {
        if (++this.ticks % READ_EVERY_TICKS != 0 || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        for (final Map.Entry<String, Long> entry : EssenceReadings.fromTab(TabListUtil.lines()).entrySet()) {
            final Long previous = this.last.put(entry.getKey(), entry.getValue());
            if (previous != null && entry.getValue() > previous) {
                EventListenerRegistry.REGISTRY.fireEvent(new EssenceGainEvent(entry.getKey(), entry.getValue() - previous));
            }
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }
}
