package de.vantrex.skysens.client.features.chatfilter;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Drops collected for the next chat summary. It is due one interval after the first drop collected since the last one.
 * Times are passed in, no Minecraft types.
 */
final class DropSummary<N> {

    private final Map<String, DropTally<N>> drops = new LinkedHashMap<>();
    private long firstDropMs;

    void add(String id, N name, long amount, double coins, long now) {
        if (this.drops.isEmpty()) {
            this.firstDropMs = now;
        }
        final DropTally<N> tally = this.drops.get(id);
        this.drops.put(id, tally == null ? new DropTally<>(name, amount, coins) : tally.plus(amount, coins));
    }

    boolean isEmpty() {
        return this.drops.isEmpty();
    }

    boolean isDue(long now, long intervalMs) {
        return !this.drops.isEmpty() && now - this.firstDropMs >= intervalMs;
    }

    /** Takes out everything collected, most valuable first. */
    List<DropTally<N>> drain() {
        final List<DropTally<N>> sorted = this.drops.values().stream()
                .sorted(Comparator.comparingDouble((DropTally<N> tally) -> tally.coins()).reversed())
                .toList();
        this.drops.clear();
        return sorted;
    }

    void clear() {
        this.drops.clear();
    }

}
