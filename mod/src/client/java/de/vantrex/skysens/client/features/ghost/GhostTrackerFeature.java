package de.vantrex.skysens.client.features.ghost;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.TabWidgetHints;
import de.vantrex.skysens.client.skyblock.event.ProfileChangeEvent;
import de.vantrex.skysens.client.skyblock.event.PurseChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.skyblock.location.zone.DwarvenMinesZoneEnum;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.util.TabListUtil;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.CoinReasons;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SkySens' own ghost tracker (T028), modelled on SkyHanni's {@code GhostTracker}. Ghost drops come through the drop
 * pipeline (activity "Ghosts" in The Mist, {@code ProfitService.detectActivity()}); this adds:
 * <ul>
 *     <li>Kills: {@code ghost.kill} with the increase of the Ghost kill count in the tab list's Bestiary widget
 *     ({@link GhostBestiary}). The first reading after joining or a profile change is a baseline. If the widget shows
 *     no Ghost line in The Mist, a one-time hint says to enable it. A maxed bestiary shows no count: no kills then.</li>
 *     <li>Coins: purse gains of 200 to 15,000 coins that {@code CoinsTracker} couldn't explain ({@code OTHER}) while in
 *     The Mist are ghost kill coins (SkyHanni's range), and "The ghost's death materialized 1,000,000 coins from the
 *     mists!" (Bag of Cash, from SkyHanni's source, not in the user's logs) is booked as well. Both are "Ghosts"
 *     profit.</li>
 * </ul>
 * Client thread, only on SkyBlock.
 */
@SkySensFeature
public class GhostTrackerFeature implements AfterTickFeature, RawGameMessageListeningFeature {

    static final double MIN_KILL_COINS = 200;
    static final double MAX_KILL_COINS = 15_000;
    static final Pattern BAG_OF_CASH = Pattern.compile("^The ghost's death materialized ([\\d,]+) coins from the mists!$");
    private static final String KEY = "GHOST";
    private static final int READ_EVERY_TICKS = 20;
    /** How long in The Mist without a Ghost line before the widget hint. */
    private static final int HINT_AFTER_READS = 30;
    private static final long MAX_EVENTS_PER_READ = 50;

    private int ticks;
    /** The last kill count read; -1 = no baseline. */
    private long lastKills = -1;
    private int readsWithoutLine;

    public GhostTrackerFeature() {
        EventListenerRegistry.REGISTRY.registerListener(this::onPurseChange, PurseChangeEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> this.lastKills = -1, SkyblockJoinEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> this.lastKills = -1, ProfileChangeEvent.class);
    }

    static boolean isGhostCoins(String reason, double coins) {
        return CoinReasons.OTHER.equals(reason) && coins >= MIN_KILL_COINS && coins <= MAX_KILL_COINS;
    }

    private void onPurseChange(PurseChangeEvent event) {
        if (inTheMist() && isGhostCoins(event.getReason(), event.getCoins())) {
            ProfitService.getInstance().record(ProfitService.GHOSTS, event.getCoins());
        }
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
        final Matcher bag = BAG_OF_CASH.matcher(text.trim());
        if (bag.matches()) {
            ProfitService.getInstance().record(ProfitService.GHOSTS, Double.parseDouble(bag.group(1).replace(",", "")));
        }
    }

    @Override
    public void afterTick() {
        if (++this.ticks % READ_EVERY_TICKS != 0 || !SkysensClient.getInstance().isOnSkyBlock() || !inTheMist()) {
            return;
        }
        final long kills = GhostBestiary.kills(TabListUtil.lines());
        if (kills == GhostBestiary.ABSENT) {
            if (++this.readsWithoutLine == HINT_AFTER_READS) {
                TabWidgetHints.showOnce(TabWidgetHints.BESTIARY, "§7Ghost kills are counted from the Bestiary widget in the "
                        + "tab list. Enable it with §f/tab§7 (Dwarven Mines) so it shows Ghost.");
            }
            return;
        }
        this.readsWithoutLine = 0;
        if (kills == GhostBestiary.MAX) {
            this.lastKills = -1;
            return;
        }
        if (this.lastKills >= 0 && kills > this.lastKills) {
            recordKills(kills - this.lastKills);
        }
        // a lower count (a new bestiary level counting from 0) is a new baseline
        this.lastKills = kills;
    }

    /**
     * One event per kill, so the dashboard counts kills like runs. A jump larger than {@link #MAX_EVENTS_PER_READ}
     * (the widget was hidden for a while) is one event with all of them as {@code amount}.
     */
    private static void recordKills(long kills) {
        if (kills > MAX_EVENTS_PER_READ) {
            BiRecorder.getInstance().record(killEvent(kills));
            return;
        }
        for (long i = 0; i < kills; i++) {
            BiRecorder.getInstance().record(killEvent(1));
        }
    }

    private static BiEvent killEvent(long amount) {
        return BiEvent.delta(EventTypes.GHOST_KILL).key(KEY).amount(amount)
                .attribute(AttributeKeys.ACTIVITY, ProfitService.GHOSTS)
                .attribute(AttributeKeys.ACTIVITY_GROUP, ProfitService.activityGroup(ProfitService.GHOSTS));
    }

    private static boolean inTheMist() {
        final LocationService locations = LocationService.getInstance();
        return locations.getCurrentLocation() == SkyblockLocationEnum.DWARVEN_MINES && locations.getCurrentZone() != null
                && locations.getCurrentZone().getZoneEnum() == DwarvenMinesZoneEnum.THE_MIST;
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
