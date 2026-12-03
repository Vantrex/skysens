package de.vantrex.skysens.client.skyblock.profit;

import de.vantrex.skysens.client.integration.skyhanni.SkyHanniTrackerReader;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.skyblock.fishing.FishingActivity;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.zone.DwarvenMinesZoneEnum;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.diana.DianaTracker;
import de.vantrex.skysens.client.skyblock.slayer.SlayerTracker;
import lombok.Getter;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Profit tracking for {@code !profit}.
 * <ul>
 *     <li>Overall: with SkyHanni installed and selected as the tracker, the sum of SkyHanni's trackers and SkySens' reward chest trackers,
 *     otherwise SkySens' own tracker of everything it values (rare drops and reward chests). Its uptime is
 *     the time spent on SkyBlock, except for the all-time sum of SkyHanni's trackers, which uses the
 *     trackers' summed active time (see {@link OverallProfit}).</li>
 *     <li>Activities: the tracker that gained most recently. SkyHanni's trackers (Slayer, Fishing, ...) when
 *     SkyHanni is installed, SkySens' own per-activity trackers otherwise. Reward chests are always tracked
 *     by SkySens, SkyHanni has no tracker for them.</li>
 * </ul>
 * Session values live in memory, all-time values in {@link ProfitRepository}. Called on the client thread.
 */
public final class ProfitService {

    public static final String DUNGEONS = "Dungeons";
    public static final String KUUDRA = "Kuudra";
    public static final String SLAYER = "Slayer";
    public static final String DIANA = "Diana";
    /** SkySens' own fishing tracker (T024): sea creatures, treasure, trophy fish and the drops while fishing. */
    public static final String FISHING = "Fishing";
    /** Garden pests (T028): their kill loot and pest rare drops. Named like SkyHanni's tracker it replaces. */
    public static final String PESTS = "Pests";
    /** Everything else on the Garden (T028): crops (sack drops) and visitor offers. */
    public static final String GARDEN = "Garden";
    /** The bonus crops of a Crop Fever (T038). Named like SkyHanni's tracker it replaces; part of the Garden group. */
    public static final String CROP_FEVER = "Crop Fever";
    /** Ghosts in The Mist (T028): their drops and coins. Named like SkyHanni's tracker it replaces. */
    public static final String GHOSTS = "Ghosts";
    /** Glacite Mineshaft corpse loot minus the keys (T028). Named like SkyHanni's tracker it replaces. */
    public static final String CORPSES = "Corpses";
    /** Crystal Nucleus loot bundles minus the run's costs (T028). Named like SkyHanni's tracker it replaces. */
    public static final String CRYSTAL_NUCLEUS = "Crystal Nucleus";
    /** Everything else on the mining islands (T028): mined drops, Pristine gems, treasure chests. */
    public static final String MINING = "Mining";
    /** Fossil Excavator runs minus the Suspicious Scrap used (T037). Named like SkyHanni's tracker it replaces. */
    public static final String FOSSIL_EXCAVATOR = "Fossil Excavator";

    /**
     * Activities SkySens tracks itself. With SkyHanni as the tracker, its trackers of the same name are left out
     * (nothing is counted twice) and these are added to the overall instead.
     */
    private static final Set<String> OWN_ACTIVITIES = Set.of(DUNGEONS, KUUDRA, SLAYER, DIANA, FISHING,
            PESTS, GARDEN, CROP_FEVER, GHOSTS, CORPSES, CRYSTAL_NUCLEUS, MINING, FOSSIL_EXCAVATOR);
    /**
     * The broad group of a fine activity (BI attribute {@code activityGroup}, T028): Mining = Corpses + Crystal
     * Nucleus + Mining, Garden = Pests + Garden, Ghosts = Ghosts. The values are persisted names.
     */
    private static final Map<String, String> ACTIVITY_GROUPS = Map.of(
            CORPSES, MINING, CRYSTAL_NUCLEUS, MINING, MINING, MINING, FOSSIL_EXCAVATOR, MINING,
            PESTS, GARDEN, GARDEN, GARDEN, CROP_FEVER, GARDEN,
            GHOSTS, GHOSTS);

    /** A tick gap longer than this is a lag spike or a paused game, not time played. */
    private static final long MAX_TICK_GAP_MS = 1000;

    /** Stands in for SkyHanni's profile when SkySens' own tracker is used. */
    private static final Object OWN_PROFILE = new Object();

    @Getter
    private static final ProfitService instance = new ProfitService();

    private final SkyHanniTrackerReader skyHanni = new SkyHanniTrackerReader();
    private final ProfitStats sessionOverall = new ProfitStats();
    private final Map<String, ProfitStats> sessionActivities = new HashMap<>();
    private long lastTickMs;
    /** The session overall when the current day started (empty at launch), today's part is everything after it. */
    private ProfitStats dayBaseline = new ProfitStats();
    private LocalDate currentDay = LocalDate.now();
    private long lastDayCheckMs;
    private long lastSampleMs;
    /** The last session overall that was read while on SkyBlock, its profile is {@link #snapshotProfile}. */
    private ProfitStats lastSnapshot = new ProfitStats();
    private Object snapshotProfile;

    /** Profit of one tracker, for a session or all time. */
    public record ActivityProfit(@NotNull String name, @NotNull ProfitStats stats, @NotNull String source) {
    }

    /**
     * Overall profit. {@code timeOnSkyBlock} tells what its uptime is: the time spent on SkyBlock, or (all-time
     * SkyHanni totals) the trackers' summed active time.
     */
    public record OverallProfit(@NotNull ProfitStats stats, boolean timeOnSkyBlock) {
    }

    private ProfitService() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            this.countUptime();
            this.checkDayChange();
        });
        // runs before the shutdown hook that saves the repositories
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> this.foldDay());
    }

    private void countUptime() {
        final long now = System.currentTimeMillis();
        final long gap = now - this.lastTickMs;
        this.lastTickMs = now;
        if (!isEnabled() || !SkysensClient.getInstance().isOnSkyBlock() || gap <= 0 || gap > MAX_TICK_GAP_MS) {
            return;
        }
        this.sessionOverall.uptimeMs += gap;
        repository().overall.uptimeMs += gap;
    }

    /** At local midnight, stores what was made on the old day and starts counting the new one. */
    private void checkDayChange() {
        final long now = System.currentTimeMillis();
        if (now - this.lastDayCheckMs < 1000) {
            return;
        }
        this.lastDayCheckMs = now;
        // reading SkyHanni is heavy, so only sample once a minute
        if (now - this.lastSampleMs >= 60_000) {
            this.lastSampleMs = now;
            this.sampleDay();
        }
        final LocalDate today = LocalDate.now();
        if (today.equals(this.currentDay)) {
            return;
        }
        this.foldDay();
        this.currentDay = today;
        repository().day = today.toString();
        repository().dayStats = new ProfitStats();
    }

    /**
     * Takes a snapshot of the session overall, but only where it is comparable to the baseline: on SkyBlock, and
     * with SkyHanni on a known profile. SkyHanni's sessions are per profile, so on a profile change what the old
     * profile made is stored and the baseline starts over.
     */
    private synchronized void sampleDay() {
        if (!isEnabled() || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final boolean useSkyHanni = this.useSkyHanni();
        final Object profile = useSkyHanni ? this.skyHanni.currentProfile() : OWN_PROFILE;
        if (profile == null) {
            return;
        }
        final ProfitStats current = copyOf(this.getOverall(false).stats());
        if (this.snapshotProfile != null && profile != this.snapshotProfile) {
            this.storeDayPart();
            this.dayBaseline = current;
        }
        this.lastSnapshot = current;
        this.snapshotProfile = profile;
    }

    /** Adds today's part (last snapshot minus baseline) to the repository, replacing it if it holds an older day. */
    private void storeDayPart() {
        final String day = this.currentDay.toString();
        if (!day.equals(repository().day) || repository().dayStats == null) {
            repository().day = day;
            repository().dayStats = new ProfitStats();
        }
        addTo(repository().dayStats, diff(this.lastSnapshot, this.dayBaseline));
        this.dayBaseline = this.lastSnapshot;
    }

    /** Stores today's part and restarts the baseline, so nothing is counted twice. */
    private synchronized void foldDay() {
        this.sampleDay();
        this.storeDayPart();
    }

    /** Overall profit made today, across game sessions. Its uptime is the time on SkyBlock. */
    public @NotNull OverallProfit getDay() {
        this.sampleDay();
        final ProfitStats day = new ProfitStats();
        if (LocalDate.now().toString().equals(repository().day)) {
            addTo(day, repository().dayStats);
        }
        addTo(day, diff(this.lastSnapshot, this.dayBaseline));
        return new OverallProfit(day, true);
    }

    /** After a session reset: the baseline is the current overall, or the last snapshot while it can't be read. */
    private void rebaseDay() {
        this.sampleDay();
        this.dayBaseline = this.lastSnapshot;
    }

    private static ProfitStats copyOf(ProfitStats stats) {
        final ProfitStats copy = new ProfitStats();
        addTo(copy, stats);
        return copy;
    }

    private static ProfitStats diff(ProfitStats current, ProfitStats baseline) {
        final ProfitStats diff = new ProfitStats();
        diff.profit = current.profit - baseline.profit;
        diff.events = current.events - baseline.events;
        // a session reset by the user (SkyHanni's trackers) can make this negative: no negative time, profit as-is
        diff.uptimeMs = Math.max(0, current.uptimeMs - baseline.uptimeMs);
        return diff;
    }

    /** Records a gain (or a loss, if negative) for an activity and the overall tracker. */
    public void record(@NotNull String activity, double amount) {
        this.record(activity, amount, null);
    }

    /** As {@link #record(String, double)}; {@code slayerBoss} (e.g. {@code REVENANT_5}) is kept on the BI event if known. */
    public void record(@NotNull String activity, double amount, @Nullable String slayerBoss) {
        if (!isEnabled()) {
            return;
        }
        final long now = System.currentTimeMillis();
        final long afkTimeout = afkTimeoutMs();
        // overall uptime comes from time on SkyBlock, not from gaps between gains
        this.sessionOverall.add(amount, now, 0);
        repository().overall.add(amount, now, 0);
        this.sessionActivities.computeIfAbsent(activity, name -> new ProfitStats()).add(amount, now, afkTimeout);
        repository().activities.computeIfAbsent(activity, name -> new ProfitStats()).add(amount, now, afkTimeout);
        // additive: the local numbers above stay the source for !profit, BI only gets a copy of the gain
        BiRecorder.getInstance().record(BiEvent.delta(EventTypes.PROFIT_GAIN).key(activity).coins(amount)
                .attribute(AttributeKeys.SLAYER_BOSS, slayerBoss)
                .attribute(AttributeKeys.ACTIVITY_GROUP, activityGroup(activity)));
    }

    public @NotNull OverallProfit getOverall(boolean allTime) {
        final ProfitStats own = allTime ? repository().overall : this.sessionOverall;
        if (!this.useSkyHanni()) {
            return new OverallProfit(own, true);
        }
        final List<SkyHanniTrackerReader.TrackerProfit> trackers = this.skyHanni.read();
        if (!this.skyHanni.isAvailable()) {
            return new OverallProfit(own, true);
        }
        // SkyHanni's trackers see every drop (sacks included), SkySens' rare drop messages only some of them,
        // so add up SkyHanni's trackers and the reward chests SkyHanni doesn't track
        final ProfitStats overall = new ProfitStats();
        for (final SkyHanniTrackerReader.TrackerProfit tracker : trackers) {
            if (!isReplacedSkyHanniTracker(tracker.name())) {
                addTo(overall, allTime ? tracker.total() : tracker.session());
            }
        }
        for (final String activity : OWN_ACTIVITIES) {
            addTo(overall, (allTime ? repository().activities : this.sessionActivities).get(activity));
        }
        // all-time SkyHanni totals predate SkySens' time on SkyBlock, so use the trackers' own uptimes there
        if (!allTime) {
            overall.uptimeMs = own.uptimeMs;
        }
        return new OverallProfit(overall, !allTime);
    }

    private static void addTo(ProfitStats target, @Nullable ProfitStats stats) {
        if (stats == null) {
            return;
        }
        target.profit += stats.profit;
        target.events += stats.events;
        target.uptimeMs += stats.uptimeMs;
        target.lastUpdateMs = Math.max(target.lastUpdateMs, stats.lastUpdateMs);
    }

    private boolean useSkyHanni() {
        return SkysensConfig.getInstance().generalCategory.profitTracker.source == ProfitSourceEnum.SKYHANNI
                && this.skyHanni.isAvailable();
    }

    /** The activity that gained most recently, or null if nothing was tracked yet. */
    public @Nullable ActivityProfit getCurrentActivity(boolean allTime) {
        ActivityProfit current = null;
        long currentUpdate = 0;
        final boolean useSkyHanni = this.useSkyHanni();
        if (useSkyHanni) {
            for (final SkyHanniTrackerReader.TrackerProfit tracker : this.skyHanni.read()) {
                if (isReplacedSkyHanniTracker(tracker.name())) {
                    continue;
                }
                final ProfitStats stats = allTime ? tracker.total() : tracker.session();
                if (stats.lastUpdateMs > currentUpdate) {
                    currentUpdate = stats.lastUpdateMs;
                    current = new ActivityProfit(tracker.name(), stats, "SkyHanni");
                }
            }
        }
        for (final Map.Entry<String, ProfitStats> activity : this.sessionActivities.entrySet()) {
            // with SkyHanni installed, only report what SkySens tracks itself
            if (useSkyHanni && !isOwnActivity(activity.getKey())) {
                continue;
            }
            final ProfitStats session = activity.getValue();
            if (session.lastUpdateMs > currentUpdate) {
                currentUpdate = session.lastUpdateMs;
                final ProfitStats stats = allTime
                        ? repository().activities.getOrDefault(activity.getKey(), session)
                        : session;
                current = new ActivityProfit(activity.getKey(), stats.withLiveUptime(System.currentTimeMillis(), afkTimeoutMs()), "SkySens");
            }
        }
        return current;
    }

    /** Removes the all-time reward chest activities, so they match the reset chest profit. */
    public void resetAllTimeChests() {
        repository().activities.remove(DUNGEONS);
        repository().activities.remove(KUUDRA);
    }

    /** Removes the session reward chest activities, so they match the reset chest profit. */
    public void resetSessionChests() {
        // the chests are part of the session overall, keep what they made in today's profit
        this.foldDay();
        this.sessionActivities.remove(DUNGEONS);
        this.sessionActivities.remove(KUUDRA);
        this.rebaseDay();
    }

    public void resetSession() {
        this.foldDay();
        this.sessionOverall.reset();
        this.sessionActivities.clear();
        this.rebaseDay();
    }

    /**
     * What the player is doing right now, for drops: "Diana" during the ritual, "Slayer" during a slayer quest that is
     * being worked on ({@code SlayerTracker.isQuestProgressing()}, not one forgotten on the sidebar),
     * "Fishing" while fishing, "Ghosts" in The Mist, "Mining" on the mining islands, "Garden" on the Garden, else the
     * island.
     */
    public static @NotNull String detectActivity() {
        final String signalled = ActivityDecision.activity(DianaTracker.getInstance().isDoingDiana(),
                SlayerTracker.getInstance().isQuestProgressing(), FishingActivity.isActive());
        if (signalled != null) {
            return signalled;
        }
        final LocationService locations = LocationService.getInstance();
        final SkyblockLocationEnum location = locations.getCurrentLocation();
        if (location == null) {
            return "SkyBlock";
        }
        return switch (location) {
            case DWARVEN_MINES -> locations.getCurrentZone() != null
                    && locations.getCurrentZone().getZoneEnum() == DwarvenMinesZoneEnum.THE_MIST ? GHOSTS : MINING;
            case CRYSTAL_HOLLOWS, MINESHAFT -> MINING;
            case THE_GARDEN -> GARDEN;
            default -> location.getDisplayName();
        };
    }

    /** The broad group of an activity ("Mining" for "Corpses"), null if it has none. */
    public static @Nullable String activityGroup(@Nullable String activity) {
        return activity == null ? null : ACTIVITY_GROUPS.get(activity);
    }

    public static boolean isOwnActivity(String activity) {
        return OWN_ACTIVITIES.contains(activity);
    }

    /** Whether a SkyHanni tracker ("Slayer", "Slayer (Zombie)") covers an activity SkySens tracks itself. */
    public static boolean isReplacedSkyHanniTracker(String skyHanniName) {
        for (final String activity : OWN_ACTIVITIES) {
            if (skyHanniName.equals(activity) || skyHanniName.startsWith(activity + " (")) {
                return true;
            }
        }
        return false;
    }

    public static boolean isChestActivity(String activity) {
        return DUNGEONS.equals(activity) || KUUDRA.equals(activity);
    }

    private static boolean isEnabled() {
        return SkysensConfig.getInstance().generalCategory.profitTracker.enabled;
    }

    private static long afkTimeoutMs() {
        return (long) (SkysensConfig.getInstance().generalCategory.profitTracker.afkTimeoutMinutes * 60_000);
    }

    private static ProfitRepository repository() {
        return RepositoryRegistry.PROFIT_REPOSITORY;
    }

}
