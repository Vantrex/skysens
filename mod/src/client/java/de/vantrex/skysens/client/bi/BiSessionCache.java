package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.shared.bi.event.EventKind;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * In-memory totals of the current SkyBlock session (join to quit), by event type and key. Fed with every recorded
 * event whether BI is on or off, and never touches disk or network, so the "this session" views (HUD, the
 * dashboard's live view) work without the backend. Generic over types: a new event type needs no change here.
 * <ul>
 *     <li>{@code DELTA}: amount and coins are summed.</li>
 *     <li>{@code SNAPSHOT}: amount is the latest reading.</li>
 *     <li>{@code SPAN}: durations are summed (amount too, if given).</li>
 *     <li>{@code count} is the number of events in every kind.</li>
 * </ul>
 * Thread-safe (synchronized); written on the client thread.
 */
public final class BiSessionCache {

    /** Totals of one type and key. */
    public record Totals(double amount, double coins, long count, long durationMs) {
        static final Totals EMPTY = new Totals(0, 0, 0, 0);

        Totals plus(Totals other) {
            return new Totals(amount + other.amount, coins + other.coins, count + other.count,
                    durationMs + other.durationMs);
        }
    }

    private static final String NO_KEY = "";

    private final Map<String, Map<String, Totals>> totals = new HashMap<>();
    private long startedAt = System.currentTimeMillis();

    synchronized void add(@NotNull String type, @NotNull EventKind kind, @Nullable String key, @Nullable Double amount,
                          @Nullable Double coins, @Nullable Long durationMs) {
        if (type.startsWith(EventTypes.NETWORTH_PREFIX)) {
            return; // networth readings are big snapshots with their own tab, never a session total
        }
        final Map<String, Totals> byKey = totals.computeIfAbsent(type, t -> new LinkedHashMap<>());
        final String k = key == null ? NO_KEY : key;
        final Totals old = byKey.getOrDefault(k, Totals.EMPTY);
        final double a = amount == null ? 0 : amount;
        final double c = coins == null ? 0 : coins;
        final long d = durationMs == null ? 0 : durationMs;
        final Totals updated = kind == EventKind.SNAPSHOT
                ? new Totals(amount == null ? old.amount() : a, old.coins() + c, old.count() + 1, old.durationMs() + d)
                : new Totals(old.amount() + a, old.coins() + c, old.count() + 1, old.durationMs() + d);
        byKey.put(k, updated);
    }

    /** Starts a new session: forgets all totals. */
    synchronized void reset() {
        totals.clear();
        startedAt = System.currentTimeMillis();
    }

    /** When the current session started (epoch millis). */
    public synchronized long startedAt() {
        return startedAt;
    }

    /** Totals of one type and key ({@code null} key = events without a key). */
    public synchronized @NotNull Totals get(@NotNull String type, @Nullable String key) {
        final Map<String, Totals> byKey = totals.get(type);
        return byKey == null ? Totals.EMPTY : byKey.getOrDefault(key == null ? NO_KEY : key, Totals.EMPTY);
    }

    /** Totals of one type per key (copy; the key of keyless events is {@code ""}). */
    public synchronized @NotNull Map<String, Totals> byKey(@NotNull String type) {
        final Map<String, Totals> byKey = totals.get(type);
        return byKey == null ? Map.of() : Map.copyOf(byKey);
    }

    /** Totals of one type over all keys. For SNAPSHOT types the amount is the sum of each key's latest reading. */
    public synchronized @NotNull Totals total(@NotNull String type) {
        final Map<String, Totals> byKey = totals.get(type);
        Totals sum = Totals.EMPTY;
        if (byKey != null) {
            for (Totals t : byKey.values()) {
                sum = sum.plus(t);
            }
        }
        return sum;
    }

    /** Totals of all types whose name starts with {@code prefix} (e.g. {@code "profit."}), per type. */
    public synchronized @NotNull Map<String, Totals> totalsByType(@NotNull String prefix) {
        final Map<String, Totals> out = new LinkedHashMap<>();
        for (String type : totals.keySet()) {
            if (type.startsWith(prefix)) {
                out.put(type, total(type));
            }
        }
        return out;
    }
}
