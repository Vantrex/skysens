package de.vantrex.skysens.client.features.slayer.profit;

import com.google.gson.annotations.Expose;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * All-time slayer profit per boss, saved as {@code repositories/SlayerProfitRepository.json}. Don't rename the class
 * or its fields, they are the file name and the JSON keys. Also the shape of the session numbers in memory.
 */
public class SlayerProfitRepository {

    /** Per boss key ({@link SlayerBossKey}, e.g. {@code REVENANT_5}). */
    @Expose
    public Map<String, BossProfit> bosses = new HashMap<>();

    public @NotNull BossProfit boss(@NotNull String key) {
        return this.bosses.computeIfAbsent(key, k -> new BossProfit());
    }

    /** What one boss (type and tier) made. */
    public static class BossProfit {
        /** Completed quests. */
        @Expose
        public long kills;
        /** Quests that ended in "SLAYER QUEST FAILED!". */
        @Expose
        public long failed;
        /** Value of the drops during the quests, at the price when they dropped. */
        @Expose
        public double revenue;
        /** What starting the quests cost (bank or purse), only where it was seen. */
        @Expose
        public double cost;
        /** Quests whose cost was seen, to tell a quest with an unknown cost from a free one. */
        @Expose
        public long costKnown;
        /** Time spent on the quests, without idle stretches (see {@code SlayerService.onTick}). */
        @Expose
        public long activeMs;
        /** Item id to what dropped of it, RNG drops included. */
        @Expose
        public Map<String, ItemTotal> items = new HashMap<>();

        public double profit() {
            return this.revenue - this.cost;
        }

        /** Profit per completed boss, NaN without kills. */
        public double perBoss() {
            return this.kills == 0 ? Double.NaN : this.profit() / this.kills;
        }

        /** Profit per hour of questing, NaN while there is too little time for a meaningful rate. */
        public double perHour() {
            return this.activeMs < 60_000 ? Double.NaN : this.profit() / (this.activeMs / 3_600_000.0);
        }

        public void addItem(@NotNull String id, long amount, double coins) {
            final ItemTotal total = this.items.computeIfAbsent(id, k -> new ItemTotal());
            total.amount += amount;
            total.coins += coins;
        }
    }

    public static class ItemTotal {
        @Expose
        public long amount;
        @Expose
        public double coins;
    }

}
