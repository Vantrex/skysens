package de.vantrex.skysens.client.skyblock.profit;

import com.google.gson.annotations.Expose;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/** All-time profit, saved to config/skysens/repositories/ProfitRepository.json. */
@NoArgsConstructor
public class ProfitRepository {

    @Expose
    public ProfitStats overall = new ProfitStats();

    /** The local date (ISO) that {@link #dayStats} belongs to, null before the first profit. */
    @Expose
    public String day;

    /** Overall profit and uptime made on {@link #day} in earlier game sessions. */
    @Expose
    public ProfitStats dayStats = new ProfitStats();

    /** Activity name ("Dungeons", "Slayer", "Crimson Isle", ...) to its profit. */
    @Expose
    public Map<String, ProfitStats> activities = new HashMap<>();

    @Expose
    public DungeonChestStats dungeonChests = new DungeonChestStats();

    @NoArgsConstructor
    public static class DungeonChestStats {
        @Expose
        public long chests;
        @Expose
        public double revenue;
        @Expose
        public double cost;
        /** The same totals per BI key ({@code DUNGEON_M7}, {@code KUUDRA_T5}); only chests since this was added. */
        @Expose
        public Map<String, DungeonChestStats> byKey = new HashMap<>();

        public double profit() {
            return this.revenue - this.cost;
        }

        public void add(double revenue, double cost) {
            this.chests++;
            this.revenue += revenue;
            this.cost += cost;
        }

        /** Adds a chest to the totals of {@code key} (not to these totals, call {@link #add} for that). */
        public void addTo(String key, double revenue, double cost) {
            if (this.byKey == null) {
                this.byKey = new HashMap<>();
            }
            this.byKey.computeIfAbsent(key, k -> new DungeonChestStats()).add(revenue, cost);
        }

        public void reset() {
            this.byKey = new HashMap<>();
            this.chests = 0;
            this.revenue = 0;
            this.cost = 0;
        }
    }

}
