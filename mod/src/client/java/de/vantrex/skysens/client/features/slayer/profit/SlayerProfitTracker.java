package de.vantrex.skysens.client.features.slayer.profit;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.player.PurseParser;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.features.slayer.rng.SlayerTypeEnum;
import de.vantrex.skysens.client.skyblock.diana.DianaDropCatalog;
import de.vantrex.skysens.client.skyblock.drop.ChatDrop;
import de.vantrex.skysens.client.skyblock.drop.ItemDrop;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.event.LocationChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.skyblock.event.SlayerBossSpawnEvent;
import de.vantrex.skysens.client.skyblock.event.SlayerQuestEndEvent;
import de.vantrex.skysens.client.skyblock.event.SlayerQuestStartEvent;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.skyblock.slayer.SlayerTracker;
import de.vantrex.skysens.client.util.ScoreboardUtil;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalLong;

/**
 * SkySens' own slayer profit tracker (replaces SkyHanni's for {@code !profit}). Per boss (type and tier, e.g.
 * {@code REVENANT_5}) it adds up
 * <ul>
 *     <li>the drops of the quest, from {@link ItemDropEvent} (never from chat or sacks itself, so a drop is counted once,
 *     see {@code docs/architecture/bi.md#drops-t027}), RNG drops included, attributed by {@link QuestAttribution}: the
 *     running quest only takes drops while the player is slaying (drop activity {@code Slayer}), see
 *     {@link #claims};</li>
 *     <li>the cost of starting the quest, from {@link QuestCostDetector} (auto-slayer bank line or purse decrease);</li>
 *     <li>kills, failed quests and the time spent.</li>
 * </ul>
 * Everything is also recorded on {@link ProfitService}'s "Slayer" activity as it happens, so {@code !profit} stays live,
 * and the all-time numbers go to {@link SlayerProfitRepository}. The per-boss numbers of a quest are booked when it ends;
 * a drop that arrives after that (within the grace of {@link QuestAttribution}) is booked straight away.
 * Read-only: sidebar and chat. Called on the client thread.
 */
public final class SlayerProfitTracker implements RawGameMessageListeningFeature, AfterTickFeature {

    public static final String ACTIVITY = "Slayer";
    private static final int PURSE_INTERVAL_TICKS = 10;
    private static final String UNKNOWN_BOSS = "UNKNOWN";

    @Getter
    private static final SlayerProfitTracker instance = new SlayerProfitTracker();

    /** This game session, same shape as the saved all-time numbers. */
    private final SlayerProfitRepository session = new SlayerProfitRepository();
    private final QuestCostDetector costs = new QuestCostDetector();
    private @Nullable Quest current;
    private @Nullable Quest previous;
    private @Nullable String lastBossKey;
    private @Nullable SlayerQuestEndEvent lastEndEvent;
    private @Nullable QuestResult lastResult;
    private @Nullable ItemDropEvent pickedEvent;
    private @Nullable Quest picked;
    private QuestAttribution.Pick pickedKind = QuestAttribution.Pick.NONE;
    private int ticks;
    private Object lastLevel;

    /** What a finished quest made, for {@code slayer.boss} in BI. */
    public record QuestResult(@Nullable String bossKey, double revenue, double cost, boolean costKnown) {
    }

    private static final class Quest {
        final long startMs = System.currentTimeMillis();
        long endMs = QuestAttribution.OPEN;
        @Nullable String boss;
        double revenue;
        double cost;
        boolean costKnown;
        long activeMs;
        final Map<String, SlayerProfitRepository.ItemTotal> items = new HashMap<>();
        /** The boss key it was booked under, null while the quest is running. */
        @Nullable String bookedKey;
    }

    private SlayerProfitTracker() {
        final EventListenerRegistry registry = EventListenerRegistry.REGISTRY;
        registry.registerListener(this::onQuestStart, SlayerQuestStartEvent.class);
        registry.registerListener(this::onBossSpawn, SlayerBossSpawnEvent.class);
        registry.registerListener(this::finish, SlayerQuestEndEvent.class);
        registry.registerListener(this::onDrops, ItemDropEvent.class);
        registry.registerListener(event -> this.costs.resetPurse(), SkyblockJoinEvent.class);
        registry.registerListener(event -> this.costs.resetPurse(), SkyblockQuitEvent.class);
        registry.registerListener(event -> this.costs.resetPurse(), LocationChangeEvent.class);
    }

    // ------------------------------------------------------------ quest lifecycle

    private void onQuestStart(SlayerQuestStartEvent event) {
        if (this.current != null) {
            // the end of the last quest was missed (disconnect): close it so its drops and cost aren't lost
            this.close(this.current, SlayerQuestEndEvent.Reason.CANCELLED);
        }
        this.current = new Quest();
        this.applyCost(this.costs.onQuestStart(event.isStartSeen(), System.currentTimeMillis()));
    }

    private void onBossSpawn(SlayerBossSpawnEvent event) {
        if (this.current != null && event.getBoss() != null) {
            this.current.boss = event.getBoss();
            this.lastBossKey = SlayerBossKey.of(event.getBoss());
        }
    }

    /**
     * Finishes the running quest and books it. Idempotent per end event, so {@code BiExtrasRecorder} can ask for the
     * result in its own listener whichever runs first. Null if no quest was running.
     */
    public @Nullable QuestResult finish(@NotNull SlayerQuestEndEvent event) {
        if (event == this.lastEndEvent) {
            return this.lastResult;
        }
        this.lastEndEvent = event;
        this.lastResult = this.current == null ? null : this.close(this.current, event.getReason());
        return this.lastResult;
    }

    private QuestResult close(Quest quest, SlayerQuestEndEvent.Reason reason) {
        quest.endMs = System.currentTimeMillis();
        this.current = null;
        this.previous = quest;
        this.costs.onQuestEnd();
        final String key = this.bossKey(quest);
        quest.bookedKey = key;
        if (quest.revenue != 0 || quest.cost != 0 || quest.boss != null) {
            this.book(this.session, key, quest, reason);
            this.book(RepositoryRegistry.SLAYER_PROFIT_REPOSITORY, key, quest, reason);
        }
        return new QuestResult(this.bossKeyOrNull(quest), quest.revenue, quest.cost, quest.costKnown);
    }

    private void book(SlayerProfitRepository target, String key, Quest quest, SlayerQuestEndEvent.Reason reason) {
        final SlayerProfitRepository.BossProfit boss = target.boss(key);
        switch (reason) {
            case COMPLETED -> boss.kills++;
            case FAILED -> boss.failed++;
            case CANCELLED -> {
            }
        }
        boss.revenue += quest.revenue;
        boss.cost += quest.cost;
        if (quest.costKnown) {
            boss.costKnown++;
        }
        boss.activeMs += quest.activeMs;
        for (final Map.Entry<String, SlayerProfitRepository.ItemTotal> item : quest.items.entrySet()) {
            boss.addItem(item.getKey(), item.getValue().amount, item.getValue().coins);
        }
    }

    private String bossKey(Quest quest) {
        final String key = this.bossKeyOrNull(quest);
        return key != null ? key : UNKNOWN_BOSS;
    }

    /** The key of the quest's boss, or the last boss seen while the quest hasn't told its own yet. */
    private @Nullable String bossKeyOrNull(Quest quest) {
        final String key = SlayerBossKey.of(quest.boss);
        return key != null ? key : this.lastBossKey;
    }

    // ------------------------------------------------------------ cost

    private void applyCost(OptionalDouble cost) {
        final Quest quest = this.current;
        if (cost.isEmpty() || quest == null || quest.costKnown) {
            return;
        }
        quest.cost = cost.getAsDouble();
        quest.costKnown = true;
        ProfitService.getInstance().record(ACTIVITY, -quest.cost, this.bossKeyOrNull(quest));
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
        final OptionalDouble bank = QuestCostDetector.parseBankLine(text);
        if (bank.isPresent()) {
            this.applyCost(this.costs.onBank(bank.getAsDouble(), System.currentTimeMillis()));
        }
    }

    @Override
    public void afterTick() {
        if (++this.ticks % PURSE_INTERVAL_TICKS != 0 || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final Quest quest = this.current;
        if (quest != null) {
            final String boss = SlayerTracker.getInstance().getBoss();
            if (boss != null) {
                quest.boss = boss;
                this.lastBossKey = SlayerBossKey.of(boss);
            }
        }
        final Object level = Minecraft.getInstance().level;
        if (level != this.lastLevel) {
            // a new world: the purse shown may belong to something else
            this.lastLevel = level;
            this.costs.resetPurse();
        }
        final List<String> lines = ScoreboardUtil.getSidebarLines();
        if (lines.isEmpty()) {
            return;
        }
        final OptionalLong purse = PurseParser.parse(lines);
        if (purse.isEmpty()) {
            this.costs.resetPurse();
            return;
        }
        this.applyCost(this.costs.onPurse(purse.getAsLong(), System.currentTimeMillis()));
    }

    /** Called by {@code SlayerService} for every tick the player is not idle during a quest. */
    public void addActiveTime(long ms) {
        if (this.current != null) {
            this.current.activeMs += ms;
        }
    }

    // ------------------------------------------------------------ drops

    private @Nullable Quest pick(ItemDropEvent event) {
        if (event == this.pickedEvent) {
            return this.picked;
        }
        final Quest cur = this.current;
        final Quest prev = this.previous;
        final QuestAttribution.Pick pick = QuestAttribution.pick(
                cur == null ? null : new QuestAttribution.Span(cur.startMs, QuestAttribution.OPEN),
                prev == null ? null : new QuestAttribution.Span(prev.startMs, prev.endMs),
                System.currentTimeMillis(), event.getWindowMs());
        this.pickedEvent = event;
        this.pickedKind = pick;
        this.picked = switch (pick) {
            case CURRENT -> cur;
            case PREVIOUS -> prev;
            case NONE -> null;
        };
        return this.picked;
    }

    /** The quest that takes {@code drop} of {@code event}, null if none does ({@link QuestAttribution#claims}). */
    private @Nullable Quest claimingQuest(ItemDropEvent event, ItemDrop drop) {
        final Quest quest = this.pick(event);
        if (quest == null) {
            return null;
        }
        final SlayerTracker tracker = SlayerTracker.getInstance();
        final String boss = quest.boss != null ? quest.boss : tracker.getBoss();
        final SlayerTypeEnum type = boss == null ? null : SlayerTypeEnum.byBoss(boss);
        final boolean claimed = QuestAttribution.claims(this.pickedKind, event.getActivity(),
                tracker.isQuestProgressing(), tracker.isBossSpawned(), isDianaItem(event, drop),
                SlayerQuestItems.isSlayerItem(type, drop.id(), drop.name()));
        return claimed ? quest : null;
    }

    /** A Diana catalog item, or one dug out of a burrow ("RARE DROP! You dug out a Griffin Feather!"). */
    private static boolean isDianaItem(ItemDropEvent event, ItemDrop drop) {
        if (DianaDropCatalog.find(drop.id()) != null || DianaDropCatalog.find(drop.name()) != null) {
            return true;
        }
        final ChatDrop chat = event.getChat();
        return chat != null && chat.text().startsWith("You dug out");
    }

    /**
     * Whether this tracker takes {@code drop} of {@code event} (so nobody else adds it to the profit again). Decided per
     * drop: a sack summary can hold slayer loot and something else.
     */
    public boolean claims(@NotNull ItemDropEvent event, @NotNull ItemDrop drop) {
        return this.claimingQuest(event, drop) != null;
    }

    /** The boss key of the quest that claims {@code drop}, null if none does or the boss is not known yet. */
    public @Nullable String claimedBossKey(@NotNull ItemDropEvent event, @NotNull ItemDrop drop) {
        final Quest quest = this.claimingQuest(event, drop);
        return quest == null ? null : this.bossKeyOrNull(quest);
    }

    private void onDrops(ItemDropEvent event) {
        Quest claimed = null;
        double total = 0;
        boolean priced = false;
        for (final ItemDrop drop : event.getDrops()) {
            final Quest quest = this.claimingQuest(event, drop);
            if (quest == null) {
                continue;
            }
            claimed = quest;
            final double coins = drop.coins() == null ? 0 : drop.coins();
            quest.items.computeIfAbsent(drop.id(), id -> new SlayerProfitRepository.ItemTotal()).amount += drop.amount();
            quest.items.get(drop.id()).coins += coins;
            if (drop.coins() != null) {
                total += coins;
                priced = true;
            }
            if (quest.bookedKey != null) {
                // the quest is booked already: this drop comes late
                this.session.boss(quest.bookedKey).addItem(drop.id(), drop.amount(), coins);
                RepositoryRegistry.SLAYER_PROFIT_REPOSITORY.boss(quest.bookedKey).addItem(drop.id(), drop.amount(), coins);
            }
        }
        // one event's drops all belong to the same picked quest
        if (claimed == null) {
            return;
        }
        claimed.revenue += total;
        if (claimed.bookedKey != null) {
            this.session.boss(claimed.bookedKey).revenue += total;
            RepositoryRegistry.SLAYER_PROFIT_REPOSITORY.boss(claimed.bookedKey).revenue += total;
        }
        if (priced) {
            ProfitService.getInstance().record(ACTIVITY, total, this.bossKeyOrNull(claimed));
        }
    }

    // ------------------------------------------------------------ reading

    /** This session's numbers of a boss as the sidebar or spawn message names it ("Inferno Demonlord IV"), or null. */
    public @Nullable SlayerProfitRepository.BossProfit sessionOf(@Nullable String boss) {
        final String key = SlayerBossKey.of(boss);
        return key == null ? null : this.session.bosses.get(key);
    }

    /** This session's numbers of all bosses, by boss key. */
    public @NotNull Map<String, SlayerProfitRepository.BossProfit> session() {
        return this.session.bosses;
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
