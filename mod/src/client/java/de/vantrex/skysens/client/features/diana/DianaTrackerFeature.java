package de.vantrex.skysens.client.features.diana;

import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.feature.Feature;
import de.vantrex.skysens.client.features.slayer.profit.SlayerProfitTracker;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.diana.CrownOfAvarice;
import de.vantrex.skysens.client.skyblock.diana.DianaCounters;
import de.vantrex.skysens.client.skyblock.diana.DianaDropCatalog;
import de.vantrex.skysens.client.skyblock.diana.DianaTracker;
import de.vantrex.skysens.client.skyblock.drop.DropSignal;
import de.vantrex.skysens.client.skyblock.drop.ItemDrop;
import de.vantrex.skysens.client.skyblock.event.DianaLootShareEvent;
import de.vantrex.skysens.client.skyblock.event.DianaTreasureEvent;
import de.vantrex.skysens.client.skyblock.event.GriffinBurrowDugEvent;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.event.MythologicalMobSpawnEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.skyblock.pet.Pet;
import de.vantrex.skysens.client.skyblock.pet.PetTracker;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import lombok.Getter;


/**
 * SkySens' own Diana tracker, modelled on SBO: counts burrows, mythological mobs (also the loot share ones),
 * item drops with their "mobs since" counters and rates, and the treasure coins, for the session and all time
 * ({@link DianaCounters}). Profit goes to {@link ProfitService} under {@link ProfitService#DIANA}, so {@code !profit}
 * needs no SkyHanni for it. See {@code docs/architecture/bi.md#diana-t025}.
 * <ul>
 *   <li><b>Items</b> come from {@link ItemDropEvent} only (one event per physical drop, compactor-safe, see
 *       bi.md#drops-t027). Drops made while {@link ProfitService#detectActivity()} says Diana are counted; their
 *       profit is booked by {@code DropProfitFeature} under the same activity, so it is not booked again here.
 *       Sack drops count only for the stackable Diana items (Ancient Claws, Enchanted Gold).</li>
 *   <li><b>Coins</b> of "Wow! You dug out N coins!" are profit unless the worn Crown of Avarice (read at every coin
 *       line, it can be swapped) is still levelling: it takes them until it holds 1 billion
 *       ({@link CrownOfAvarice}). The Four-Eyed Fish (a pet item of the Griffin) gives coins per burrow without a chat
 *       line: 4,000, 2,000 for the first of a chain.</li>
 *   <li><b>Loot share</b> variants are counted separately: items that arrive within {@link #LOOT_SHARE_WINDOW_MS} of a
 *       "You received loot for assisting X!" line.</li>
 * </ul>
 * Client thread.
 */
@SkySensFeature
public final class DianaTrackerFeature implements Feature {

    @Getter
    private static final DianaTrackerFeature instance = new DianaTrackerFeature();

    /** A drop this soon after a loot share line is a loot share drop. */
    static final long LOOT_SHARE_WINDOW_MS = 5_000L;
    private static final long FIRST_BURROW_FISH_COINS = 2_000;
    private static final long BURROW_FISH_COINS = 4_000;
    /** The held item id of the pet item, as far as known; the config option covers it if this is wrong. */
    private static final String FOUR_EYED_FISH = "FOUR_EYED_FISH";

    @Getter
    private final DianaCounters session = new DianaCounters();
    private boolean askedForPetMenu;

    private DianaTrackerFeature() {
        final EventListenerRegistry registry = EventListenerRegistry.REGISTRY;
        registry.registerListener(this::onItemDrop, ItemDropEvent.class);
        registry.registerListener(this::onMob, MythologicalMobSpawnEvent.class);
        registry.registerListener(this::onLootShare, DianaLootShareEvent.class);
        registry.registerListener(this::onBurrow, GriffinBurrowDugEvent.class);
        registry.registerListener(this::onTreasure, DianaTreasureEvent.class);
        registry.registerListener(event -> this.askedForPetMenu = false, SkyblockQuitEvent.class);
    }

    /** The all-time counters. */
    public DianaCounters getTotal() {
        return RepositoryRegistry.DIANA_STATS_REPOSITORY.total;
    }

    @Override
    public boolean isActive() {
        return true;
    }

    // ---------------------------------------------------------------- events

    private void onItemDrop(ItemDropEvent event) {
        if (!ProfitService.DIANA.equals(event.getActivity())) {
            return;
        }
        final boolean lootShare = DianaTracker.getInstance().hadLootShareWithin(LOOT_SHARE_WINDOW_MS);
        for (final ItemDrop drop : event.getDrops()) {
            // a slayer quest takes its drops (and their profit) itself
            if (SlayerProfitTracker.getInstance().claims(event, drop)) {
                continue;
            }
            // a sack summary also lists whatever else went into the sacks; only the Diana stackables are ours
            if (drop.signal() == DropSignal.SACK) {
                final DianaDropCatalog.Entry entry = DianaDropCatalog.find(drop.id());
                if (entry == null || entry.source() != DianaDropCatalog.Source.STACKABLE) {
                    continue;
                }
            }
            this.session.onItem(drop.id(), drop.amount(), drop.coins(), lootShare);
            this.getTotal().onItem(drop.id(), drop.amount(), drop.coins(), lootShare);
        }
    }

    private void onMob(MythologicalMobSpawnEvent event) {
        this.session.onMob(event.getMob());
        this.getTotal().onMob(event.getMob());
    }

    private void onLootShare(DianaLootShareEvent event) {
        if (event.getMob() != null) {
            this.session.onLootShareMob(event.getMob());
            this.getTotal().onLootShareMob(event.getMob());
        }
    }

    private void onBurrow(GriffinBurrowDugEvent event) {
        this.session.onBurrow();
        this.getTotal().onBurrow();
        if (this.hasFourEyedFish()) {
            final long fish = event.getCurrent() == 1 ? FIRST_BURROW_FISH_COINS : BURROW_FISH_COINS;
            this.session.onFishCoins(fish);
            this.getTotal().onFishCoins(fish);
            ProfitService.getInstance().record(ProfitService.DIANA, fish);
        }
    }

    /**
     * Whether the active Griffin pet holds the Four-Eyed Fish. The held item is only known after the pet was seen in
     * the pets menu (a chat or tab list reading has no held item); until then the player is asked once to open it.
     */
    private boolean hasFourEyedFish() {
        final Pet pet = PetTracker.getInstance().getActivePet().orElse(null);
        if (pet == null || !"GRIFFIN".equalsIgnoreCase(pet.type())) {
            return false;
        }
        if (pet.uuid() == null) {
            if (!this.askedForPetMenu) {
                this.askedForPetMenu = true;
                ClientUtil.sendPrefixed("§7Diana: open your pets menu (/pets) once so SkySens can see whether your Griffin holds the Four-Eyed Fish.");
            }
            return false;
        }
        return FOUR_EYED_FISH.equalsIgnoreCase(pet.heldItem());
    }

    private void onTreasure(DianaTreasureEvent event) {
        final Long coins = event.getCoins();
        if (coins == null) {
            return; // dug-out items are ItemDropEvents (drop.item) and counted there
        }
        // the crown can be swapped, so look at the helmet worn right now
        final boolean credited = !CrownOfAvarice.isWornAndConsuming();
        if (credited) {
            this.session.onCoins(coins);
            this.getTotal().onCoins(coins);
            ProfitService.getInstance().record(ProfitService.DIANA, coins);
        } else {
            this.session.onConsumedCoins(coins);
            this.getTotal().onConsumedCoins(coins);
        }
        BiRecorder.getInstance().record(BiEvent.delta(EventTypes.DIANA_TREASURE).key("COINS").amount(1)
                .coins(coins).attribute(AttributeKeys.CREDITED, Boolean.toString(credited)));
    }

}
