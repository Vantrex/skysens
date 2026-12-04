package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.features.dungeon.DungeonRunCompleteEvent;
import de.vantrex.skysens.client.features.slayer.profit.SlayerProfitTracker;
import de.vantrex.skysens.client.features.slayer.rng.SlayerTypeEnum;
import de.vantrex.skysens.client.skyblock.dungeon.DungeonClass;
import de.vantrex.skysens.client.skyblock.dungeon.DungeonClassTracker;
import de.vantrex.skysens.client.skyblock.event.BitsBalanceEvent;
import de.vantrex.skysens.client.skyblock.event.CoopMemberAddEvent;
import de.vantrex.skysens.client.skyblock.event.CoopMemberJoinEvent;
import de.vantrex.skysens.client.skyblock.event.CoopMemberQuitEvent;
import de.vantrex.skysens.client.skyblock.event.CoopMemberRemoveEvent;
import de.vantrex.skysens.client.skyblock.event.EssenceGainEvent;
import de.vantrex.skysens.client.skyblock.event.GardenVisitorsChangeEvent;
import de.vantrex.skysens.client.skyblock.event.KuudraRunCompleteEvent;
import de.vantrex.skysens.client.skyblock.event.GriffinBurrowDugEvent;
import de.vantrex.skysens.client.skyblock.event.LocationChangeEvent;
import de.vantrex.skysens.client.skyblock.event.MiningEventChangeEvent;
import de.vantrex.skysens.client.skyblock.event.MotesBalanceEvent;
import de.vantrex.skysens.client.skyblock.event.MythologicalMobSpawnEvent;
import de.vantrex.skysens.client.skyblock.event.PetChangeEvent;
import de.vantrex.skysens.client.skyblock.event.PetLevelUpEvent;
import de.vantrex.skysens.client.skyblock.event.PlayerDeathEvent;
import de.vantrex.skysens.client.skyblock.event.SkillLevelUpEvent;
import de.vantrex.skysens.client.skyblock.event.SkillXpEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SlayerBossSpawnEvent;
import de.vantrex.skysens.client.skyblock.event.SlayerQuestEndEvent;
import de.vantrex.skysens.client.skyblock.event.SlayerQuestStartEvent;
import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import de.vantrex.skysens.client.skyblock.mayor.MayorService;
import de.vantrex.skysens.client.skyblock.pet.Pet;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.client.skyblock.pet.PetChangeSource;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Records the domain events the mod already fires into BI (slayer, dungeon runs, Diana, pets, mining events, Garden
 * visitors, mayor, co-op members). Pure listener glue: it changes no tracker's behaviour and only reads what the
 * events carry. Everything is read-only; co-op member names appear only in {@code coop.member.*} events.
 * Registered once from {@link BiRecorder#init()}. See {@code docs/architecture/bi.md#v1-event-types}.
 */
final class BiExtrasRecorder {

    private static final Pattern BOSS_WITH_TIER = Pattern.compile("^(.+) ([IVX]+)$");
    private static final int MAYOR_CHECK_TICKS = 100;
    private static final long MAX_SPAN_MS = 6L * 60 * 60 * 1000;

    private final BiRecorder recorder;

    private @Nullable String slayerBoss;
    private long questStartMs;
    private boolean questStartSeen;
    private long bossSpawnMs;
    /** Last Garden visitor count seen; -1 = unknown (not in the Garden, or just joined). */
    private int lastVisitors = -1;
    private @Nullable String lastMayor;
    private long mayorVersion = -1;
    private int ticks;

    BiExtrasRecorder(BiRecorder recorder) {
        this.recorder = recorder;
    }

    void register() {
        final EventListenerRegistry registry = EventListenerRegistry.REGISTRY;
        registry.registerListener(this::onQuestStart, SlayerQuestStartEvent.class);
        registry.registerListener(this::onBossSpawn, SlayerBossSpawnEvent.class);
        registry.registerListener(this::onQuestEnd, SlayerQuestEndEvent.class);
        registry.registerListener(this::onDungeonRun, DungeonRunCompleteEvent.class);
        registry.registerListener(this::onBurrow, GriffinBurrowDugEvent.class);
        registry.registerListener(this::onMob, MythologicalMobSpawnEvent.class);
        registry.registerListener(this::onPetChange, PetChangeEvent.class);
        registry.registerListener(this::onPetLevelUp, PetLevelUpEvent.class);
        registry.registerListener(this::onMiningEvent, MiningEventChangeEvent.class);
        registry.registerListener(this::onVisitors, GardenVisitorsChangeEvent.class);
        registry.registerListener(event -> this.lastVisitors = -1, SkyblockJoinEvent.class);
        registry.registerListener(event -> this.lastVisitors = -1, LocationChangeEvent.class);
        registry.registerListener(this::onCoopJoin, CoopMemberJoinEvent.class);
        registry.registerListener(this::onCoopQuit, CoopMemberQuitEvent.class);
        registry.registerListener(this::onCoopAdd, CoopMemberAddEvent.class);
        registry.registerListener(this::onCoopRemove, CoopMemberRemoveEvent.class);
        registry.registerListener(this::onDeath, PlayerDeathEvent.class);
        registry.registerListener(this::onBits, BitsBalanceEvent.class);
        registry.registerListener(this::onMotes, MotesBalanceEvent.class);
        registry.registerListener(this::onSkillXp, SkillXpEvent.class);
        registry.registerListener(this::onSkillLevelUp, SkillLevelUpEvent.class);
        registry.registerListener(this::onEssence, EssenceGainEvent.class);
        registry.registerListener(this::onKuudraRun, KuudraRunCompleteEvent.class);
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
    }

    // ------------------------------------------------------------ slayer

    private void onQuestStart(SlayerQuestStartEvent event) {
        this.slayerBoss = null;
        this.bossSpawnMs = 0;
        this.questStartMs = System.currentTimeMillis();
        this.questStartSeen = event.isStartSeen();
    }

    private void onBossSpawn(SlayerBossSpawnEvent event) {
        this.bossSpawnMs = System.currentTimeMillis();
        if (event.getBoss() != null) {
            this.slayerBoss = event.getBoss();
        }
    }

    private void onQuestEnd(SlayerQuestEndEvent event) {
        // the profit tracker books the quest (drops, cost); idempotent, so the listener order doesn't matter
        final SlayerProfitTracker.QuestResult result = SlayerProfitTracker.getInstance().finish(event);
        final String boss = this.slayerBoss;
        final long now = System.currentTimeMillis();
        final long spawnMs = this.bossSpawnMs;
        final long startMs = this.questStartMs;
        final boolean startSeen = this.questStartSeen;
        this.slayerBoss = null;
        this.bossSpawnMs = 0;
        this.questStartMs = 0;
        // a boss that was never fought (failed, cancelled at Maddox) is not a kill
        if (event.getReason() != SlayerQuestEndEvent.Reason.COMPLETED || boss == null) {
            return;
        }
        // the quest start is only known when its message was seen; otherwise time from the boss spawn
        final long from = startSeen && startMs > 0 ? startMs : spawnMs;
        if (from <= 0) {
            return;
        }
        final long duration = now - from;
        if (duration < 0 || duration > MAX_SPAN_MS) {
            return;
        }
        final Matcher matcher = BOSS_WITH_TIER.matcher(boss);
        final boolean tiered = matcher.matches();
        final String name = tiered ? matcher.group(1) : boss;
        // "Revenant Horror IV" -> REVENANT_4: the slayer type's short name and the tier as Hypixel shows it
        final SlayerTypeEnum type = SlayerTypeEnum.byBoss(boss);
        final String base = type != null ? type.name() : ItemIdUtil.toId(name);
        final String key = tiered ? base + "_" + ItemIdUtil.romanToInt(matcher.group(2)) : base;
        final BiEvent bi = BiEvent.span(EventTypes.SLAYER_BOSS, duration).key(key).amount(1);
        if (spawnMs > 0 && now >= spawnMs) {
            bi.attribute(AttributeKeys.SPAWN_TO_KILL_MS, Long.toString(now - spawnMs));
        }
        if (result != null) {
            bi.attribute(AttributeKeys.REVENUE, Double.toString(result.revenue()));
            if (result.costKnown()) {
                bi.attribute(AttributeKeys.COST, Double.toString(result.cost()));
            }
        }
        this.recorder.record(bi);
    }

    // ------------------------------------------------------------ dungeons

    private void onDungeonRun(DungeonRunCompleteEvent event) {
        final DungeonClass dungeonClass = DungeonClassTracker.getInstance().getSelectedClass();
        this.recorder.record(BiEvent.span(EventTypes.DUNGEON_RUN, Math.max(0L, event.getSeconds()) * 1_000L)
                .key(event.getFloor())
                .amount(1)
                .attribute(AttributeKeys.SCORE, Integer.toString(event.getScore()))
                .attribute(AttributeKeys.RANK, event.getRank())
                .attribute(AttributeKeys.DEATHS, Integer.toString(event.getDeaths()))
                .attribute(AttributeKeys.DUNGEON_CLASS, dungeonClass == null ? null : dungeonClass.name()));
    }

    // ------------------------------------------------------------ Diana

    private void onBurrow(GriffinBurrowDugEvent event) {
        this.recorder.record(BiEvent.delta(EventTypes.DIANA_BURROW).key("BURROW").amount(1));
    }

    private void onMob(MythologicalMobSpawnEvent event) {
        this.recorder.record(BiEvent.delta(EventTypes.DIANA_MOB).key(event.getMob().name()).amount(1));
    }

    // diana.treasure COINS (with the credited attribute) is recorded by DianaTrackerFeature once the purse shows whether
    // the coins arrived; dug-out items are drop.item with activity Diana (DropService), not recorded twice here.

    // ------------------------------------------------------------ pets

    private void onPetChange(PetChangeEvent event) {
        final Pet pet = event.getNewPet();
        // a despawn is not a pet; the first reading of the tab list is what the player already had, not a change
        if (pet == null || event.getOldPet() == null && event.getSource() == PetChangeSource.TAB_LIST) {
            return;
        }
        this.recorder.record(BiEvent.mark(EventTypes.PET_CHANGE).key(pet.type()).amount(pet.level())
                .attribute(AttributeKeys.RARITY, pet.rarity().name()));
    }

    private void onPetLevelUp(PetLevelUpEvent event) {
        final Pet pet = event.getPet();
        this.recorder.record(BiEvent.mark(EventTypes.PET_LEVELUP).key(pet.type()).amount(event.getNewLevel())
                .attribute(AttributeKeys.RARITY, pet.rarity().name()));
    }

    // ------------------------------------------------------------ sidebar events

    private void onMiningEvent(MiningEventChangeEvent event) {
        if (event.getNewEvent() != null) {
            this.recorder.record(BiEvent.mark(EventTypes.MINING_EVENT).key(ItemIdUtil.toId(event.getNewEvent())).amount(1));
        }
    }

    private void onVisitors(GardenVisitorsChangeEvent event) {
        final int previous = this.lastVisitors;
        this.lastVisitors = event.getCurrent();
        // the sidebar gives a count, not a name: only an increase is a visitor arriving (a first reading is not)
        if (previous >= 0 && event.getCurrent() > previous) {
            this.recorder.record(BiEvent.mark(EventTypes.GARDEN_VISITOR).amount(event.getCurrent() - previous));
        }
    }

    // ------------------------------------------------------------ mayor

    private void onTick(Minecraft client) {
        if (++this.ticks % MAYOR_CHECK_TICKS != 0) {
            return;
        }
        final MayorService service = MayorService.getInstance();
        final long version = service.getDataVersion();
        if (version == this.mayorVersion || !service.isDataKnown()) {
            return;
        }
        this.mayorVersion = version;
        final MayorService.Election election = service.getElection();
        final String mayor = election.mayor();
        if (mayor == null) {
            return;
        }
        final String previous = this.lastMayor;
        this.lastMayor = mayor;
        // the first reading after start is what is already in office, not a change
        if (previous != null && !previous.equals(mayor)) {
            this.recorder.record(BiEvent.mark(EventTypes.MAYOR_CHANGE).key(ItemIdUtil.toId(mayor))
                    .attribute(AttributeKeys.PERKS, String.join(", ", election.mayorPerks())));
        }
    }

    // ------------------------------------------------------------ co-op

    private void onCoopJoin(CoopMemberJoinEvent event) {
        this.recorder.record(BiEvent.mark(EventTypes.COOP_MEMBER_ONLINE).key(event.getMember()));
    }

    private void onCoopQuit(CoopMemberQuitEvent event) {
        this.recorder.record(BiEvent.mark(EventTypes.COOP_MEMBER_OFFLINE).key(event.getMember()));
    }

    private void onCoopAdd(CoopMemberAddEvent event) {
        this.recorder.record(BiEvent.mark(EventTypes.COOP_MEMBER_ADDED).key(event.getMember()));
    }

    private void onCoopRemove(CoopMemberRemoveEvent event) {
        this.recorder.record(BiEvent.mark(EventTypes.COOP_MEMBER_REMOVED).key(event.getMember()));
    }

    // ------------------------------------------------------------ deaths, bits, motes (T018, formats unverified in game)

    private void onDeath(PlayerDeathEvent event) {
        this.recorder.record(BiEvent.mark(EventTypes.PLAYER_DEATH).key(event.getCause()).amount(1));
    }

    private void onBits(BitsBalanceEvent event) {
        this.recorder.record(BiEvent.snapshot(EventTypes.BITS_BALANCE).amount(event.getBalance()));
    }

    private void onMotes(MotesBalanceEvent event) {
        this.recorder.record(BiEvent.snapshot(EventTypes.MOTES_BALANCE).amount(event.getBalance()));
    }

    private void onSkillXp(SkillXpEvent event) {
        this.recorder.record(BiEvent.delta(EventTypes.SKILL_XP).key(event.getSkill()).amount(event.getAmount()));
    }

    private void onSkillLevelUp(SkillLevelUpEvent event) {
        this.recorder.record(BiEvent.mark(EventTypes.SKILL_LEVELUP).key(event.getSkill()).amount(event.getNewLevel()));
    }

    private void onEssence(EssenceGainEvent event) {
        final BiEvent bi = BiEvent.delta(EventTypes.ESSENCE_GAIN).key(event.getType()).amount(event.getAmount());
        final OptionalDouble price = ItemPriceService.getInstance().getPriceById("ESSENCE_" + event.getType());
        if (price.isPresent()) {
            bi.coins(price.getAsDouble() * event.getAmount());
        }
        this.recorder.record(bi);
    }

    private void onKuudraRun(KuudraRunCompleteEvent event) {
        this.recorder.record(BiEvent.span(EventTypes.KUUDRA_RUN, event.getDurationMs()).key("T" + event.getTier()).amount(1)
                .attribute(AttributeKeys.RESULT, "COMPLETED"));
    }
}
