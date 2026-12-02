package de.vantrex.skysens.client.skyblock.diana;

import com.google.gson.annotations.Expose;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * What the Diana tracker counted, for one scope (session or all time), modelled on SBO: burrows, mobs by type, drops
 * (own and loot share counted separately), the number of mobs since the last drop of each tracked item and the coins.
 * Plain data plus the counting rules, no Minecraft code, unit tested. The {@code @Expose} field names are persisted
 * in {@code DianaStatsRepository.json}: never rename one.
 */
public class DianaCounters {

    @Expose
    public long burrows;
    /** Mobs that were taken down by the player (cocooned or spawned from a burrow). */
    @Expose
    public long mobs;
    /** Mobs killed by someone else that the player got loot share for. */
    @Expose
    public long lootShareMobs;
    /** {@link MythologicalMob} name to count. */
    @Expose
    public Map<String, Long> mobsByType = new HashMap<>();
    @Expose
    public Map<String, Long> lootShareMobsByType = new HashMap<>();
    /** Item id to how many dropped to the player. */
    @Expose
    public Map<String, Long> items = new HashMap<>();
    /** Item id to how many came with a loot share. */
    @Expose
    public Map<String, Long> lootShareItems = new HashMap<>();
    /** {@link DianaDropCatalog.Entry#key()} to the number of source mobs since the last own drop of it. */
    @Expose
    public Map<String, Long> since = new HashMap<>();
    @Expose
    public Map<String, Long> sinceLootShare = new HashMap<>();
    /** Value of every counted item drop, at drop time (the profit tracker holds the same value). */
    @Expose
    public double itemValue;
    /** Dug-out coins that reached the purse. */
    @Expose
    public double coins;
    /** Dug-out coins that a Crown of Avarice took instead of the purse: no profit. */
    @Expose
    public double consumedCoins;
    /** Four-Eyed Fish coins, estimated per burrow (they have no chat line). Already part of {@link #coins}. */
    @Expose
    public double fishCoins;

    public void onBurrow() {
        this.burrows++;
    }

    /** A mob of the player's own: spawned from a burrow, or cocooned. */
    public void onMob(@NotNull MythologicalMob mob) {
        this.mobs++;
        increment(this.mobsByType, mob.name(), 1);
        this.advanceSince(this.since, mob);
    }

    /** A rare mob someone else killed that the player got a loot share for. */
    public void onLootShareMob(@NotNull MythologicalMob mob) {
        this.lootShareMobs++;
        increment(this.lootShareMobsByType, mob.name(), 1);
        this.advanceSince(this.sinceLootShare, mob);
    }

    private void advanceSince(Map<String, Long> since, MythologicalMob mob) {
        for (final DianaDropCatalog.Entry entry : DianaDropCatalog.entries()) {
            final DianaDropCatalog.Source source = entry.source();
            if (source == DianaDropCatalog.Source.TREASURE || source == DianaDropCatalog.Source.STACKABLE) {
                continue;
            }
            if (source == DianaDropCatalog.Source.ANY_MOB || source.mob() == mob) {
                increment(since, entry.key(), 1);
            }
        }
    }

    /** A drop of {@code amount} of the item; {@code value} is its worth in coins, null if the price is unknown. */
    public void onItem(@NotNull String itemId, int amount, @Nullable Double value, boolean lootShare) {
        increment(lootShare ? this.lootShareItems : this.items, itemId, amount);
        if (value != null) {
            this.itemValue += value;
        }
        final DianaDropCatalog.Entry entry = DianaDropCatalog.find(itemId);
        if (entry != null) {
            (lootShare ? this.sinceLootShare : this.since).put(entry.key(), 0L);
        }
    }

    /** Dug-out coins that reached the purse. */
    public void onCoins(double amount) {
        this.coins += amount;
    }

    public void onConsumedCoins(double amount) {
        this.consumedCoins += amount;
    }

    public void onFishCoins(double amount) {
        this.fishCoins += amount;
        this.coins += amount;
    }

    /** How many of the item (own drops, or loot share ones) were counted. */
    public long count(@NotNull String itemKey, boolean lootShare) {
        final Map<String, Long> map = lootShare ? this.lootShareItems : this.items;
        long total = 0;
        for (final Map.Entry<String, Long> entry : map.entrySet()) {
            if (DianaDropCatalog.normalise(entry.getKey()).equals(itemKey)) {
                total += entry.getValue();
            }
        }
        return total;
    }

    /** Mobs since the last drop of the item, 0 if it never was counted. */
    public long since(@NotNull String itemKey, boolean lootShare) {
        return (lootShare ? this.sinceLootShare : this.since).getOrDefault(itemKey, 0L);
    }

    /** How many mobs counted toward an item's rate: the tied rare mob, or all mobs. */
    public long mobsFor(@NotNull DianaDropCatalog.Source source, boolean lootShare) {
        final MythologicalMob mob = source.mob();
        if (mob != null) {
            return (lootShare ? this.lootShareMobsByType : this.mobsByType).getOrDefault(mob.name(), 0L);
        }
        return lootShare ? this.lootShareMobs : this.mobs;
    }

    /** Drops per mob of an item (0.02 = one in 50), empty while no mob of its source was counted. */
    public @NotNull OptionalDouble rate(@NotNull DianaDropCatalog.Entry entry, boolean lootShare) {
        if (entry.source() == DianaDropCatalog.Source.TREASURE || entry.source() == DianaDropCatalog.Source.STACKABLE) {
            return OptionalDouble.empty(); // not per mob
        }
        final long mobs = this.mobsFor(entry.source(), lootShare);
        return mobs <= 0 ? OptionalDouble.empty() : OptionalDouble.of((double) this.count(entry.key(), lootShare) / mobs);
    }

    public void reset() {
        this.burrows = 0;
        this.mobs = 0;
        this.lootShareMobs = 0;
        this.mobsByType.clear();
        this.lootShareMobsByType.clear();
        this.items.clear();
        this.lootShareItems.clear();
        this.since.clear();
        this.sinceLootShare.clear();
        this.itemValue = 0;
        this.coins = 0;
        this.consumedCoins = 0;
        this.fishCoins = 0;
    }

    private static void increment(Map<String, Long> map, String key, long by) {
        map.merge(key, by, Long::sum);
    }

}
