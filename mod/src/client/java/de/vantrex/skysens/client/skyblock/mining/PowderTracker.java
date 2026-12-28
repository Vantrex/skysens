package de.vantrex.skysens.client.skyblock.mining;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.skyblock.TabWidgetHints;
import de.vantrex.skysens.client.skyblock.event.ProfileChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.util.ScoreboardUtil;
import de.vantrex.skysens.client.util.TabListUtil;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import lombok.Getter;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Powder gained (T028): one {@code powder.gain} per increase of a balance in the tab list's Powders widget, or the
 * sidebar if the widget is off ({@link PowderReadings}). This is the only source of powder: the chat lines that name
 * powder (chests, goblins, "BYE!" leaving a Mineshaft, the Metal Detector) are never added on top, they are already
 * in the balance.
 * <ul>
 *     <li>Read on the mining islands only (the widget exists there). The balance is profile-wide, so changing island
 *     keeps the last reading: powder got on the way (the Mineshaft's "BYE!" bonus) shows up at the next reading.</li>
 *     <li>The first reading after joining SkyBlock or a profile change is a baseline. A decrease is spending (HotM
 *     upgrades), never a negative gain.</li>
 *     <li>If neither shows powder for a while on a mining island, a one-time hint says to enable the widget.</li>
 * </ul>
 * Powder has no coin value, so it is no profit. Client thread.
 */
public final class PowderTracker implements AfterTickFeature {

    @Getter
    private static final PowderTracker instance = new PowderTracker();

    private static final Set<SkyblockLocationEnum> MINING_ISLANDS = Set.of(SkyblockLocationEnum.DWARVEN_MINES,
            SkyblockLocationEnum.CRYSTAL_HOLLOWS, SkyblockLocationEnum.MINESHAFT);
    private static final int READ_EVERY_TICKS = 20;
    private static final int HINT_AFTER_READS = 30;

    private final Map<String, Long> last = new HashMap<>();
    private int ticks;
    private int readsWithoutPowder;

    private PowderTracker() {
        EventListenerRegistry.REGISTRY.registerListener(event -> this.last.clear(), SkyblockJoinEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> this.last.clear(), ProfileChangeEvent.class);
    }

    @Override
    public void afterTick() {
        if (++this.ticks % READ_EVERY_TICKS != 0 || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        if (!isMiningIsland(LocationService.getInstance().getCurrentLocation())) {
            return;
        }
        Map<String, Long> powder = PowderReadings.fromTab(TabListUtil.lines());
        if (powder.isEmpty()) {
            powder = PowderReadings.fromSidebar(ScoreboardUtil.getSidebarLines());
        }
        if (powder.isEmpty()) {
            if (++this.readsWithoutPowder == HINT_AFTER_READS) {
                TabWidgetHints.showOnce(TabWidgetHints.POWDERS, "§7Powder is counted from the Powders widget in the tab list. "
                        + "Enable it with §f/tab§7 (Dwarven Mines, Crystal Hollows) to track powder.");
            }
            return;
        }
        this.readsWithoutPowder = 0;
        for (final Map.Entry<String, Long> entry : powder.entrySet()) {
            final Long previous = this.last.put(entry.getKey(), entry.getValue());
            if (previous != null && entry.getValue() > previous) {
                final String activity = ProfitService.detectActivity();
                BiRecorder.getInstance().record(BiEvent.delta(EventTypes.POWDER_GAIN).key(entry.getKey())
                        .amount(entry.getValue() - previous)
                        .attribute(AttributeKeys.ACTIVITY, activity)
                        .attribute(AttributeKeys.ACTIVITY_GROUP, ProfitService.activityGroup(activity)));
            }
        }
    }

    /** {@code location} is null on an island we don't know or without island info, and {@code Set.of} rejects null. */
    static boolean isMiningIsland(final @Nullable SkyblockLocationEnum location) {
        return location != null && MINING_ISLANDS.contains(location);
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
