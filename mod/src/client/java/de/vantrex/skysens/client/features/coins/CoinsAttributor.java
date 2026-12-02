package de.vantrex.skysens.client.features.coins;

import de.vantrex.skysens.shared.bi.event.CoinReasons;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Turns purse readings and "hints" (chat lines and BI events that explain a coin movement) into one reason per purse
 * change. Pure logic with the clock passed in, so it is unit tested; no Minecraft or BI classes.
 * <ul>
 *     <li>The first reading after a {@link #reset()} is a baseline, never a change (known vs unknown).</li>
 *     <li>A change is matched against the hints around it, in either order (the chat line can arrive before or
 *     after the sidebar updates): a set of hints whose coins add up to the diff, within their tolerances. Each hint
 *     is used once, so nothing is counted twice.</li>
 *     <li>A change nothing explains waits {@link #WAIT_MS}. Then hints with exact amounts that fit inside it
 *     explain their part and the rest is {@code OTHER}; with no such hint all of it is {@code OTHER}.</li>
 * </ul>
 */
public final class CoinsAttributor {

    /** A hint can arrive up to this long before the change it explains. */
    static final long HINT_BEFORE_MS = 5_000L;
    /** How long an unexplained change waits for a late hint. */
    static final long WAIT_MS = 3_000L;
    private static final int MAX_CANDIDATES = 10;

    /** One finished attribution. {@code coins} is signed. */
    public record Change(@NotNull String reason, long coins) {
    }

    private record Hint(String reason, double coins, double tolerance, long at) {
    }

    private record Diff(long coins, long at) {
    }

    private @Nullable Long last;
    private final List<Diff> pending = new ArrayList<>();
    private final List<Hint> hints = new ArrayList<>();

    /** Whether a baseline reading exists. */
    public boolean isKnown() {
        return last != null;
    }

    /**
     * Forget the baseline (join, island or profile change, purse not shown): the next reading is a baseline. Changes
     * already waiting for a hint stay, they happened before.
     */
    public void reset() {
        last = null;
    }

    /** A new purse reading. Returns the changes that are now explained, in time order. */
    public @NotNull List<Change> onReading(long purse, long now) {
        if (last != null && purse != last) {
            pending.add(new Diff(purse - last, now));
        }
        last = purse;
        return resolve(now);
    }

    /**
     * Something explained a coin movement: {@code coins} signed, {@code tolerance} the allowed error (abbreviated
     * amounts). Returns the changes that are now explained.
     */
    public @NotNull List<Change> addHint(@NotNull String reason, double coins, double tolerance, long now) {
        if (coins == 0) {
            return List.of();
        }
        hints.add(new Hint(reason, coins, tolerance, now));
        return resolve(now);
    }

    /** Call regularly: finishes changes that waited long enough and forgets old hints. */
    public @NotNull List<Change> poll(long now) {
        return resolve(now);
    }

    private List<Change> resolve(long now) {
        final List<Change> out = new ArrayList<>();
        for (final Iterator<Diff> it = pending.iterator(); it.hasNext(); ) {
            final Diff diff = it.next();
            final List<Hint> candidates = candidates(diff);
            final List<Hint> full = findFull(diff, candidates);
            if (full != null) {
                emit(out, diff, full);
                hints.removeAll(full);
                it.remove();
            } else if (now - diff.at >= WAIT_MS) {
                final List<Hint> partial = findPartial(diff, candidates);
                emitPartial(out, diff, partial);
                hints.removeAll(partial);
                it.remove();
            }
        }
        final long oldest = now - HINT_BEFORE_MS - WAIT_MS;
        hints.removeIf(hint -> hint.at < oldest);
        return out;
    }

    private List<Hint> candidates(Diff diff) {
        final List<Hint> result = new ArrayList<>();
        for (final Hint hint : hints) {
            if (hint.at >= diff.at - HINT_BEFORE_MS && hint.at <= diff.at + WAIT_MS) {
                result.add(hint);
            }
        }
        if (result.size() > MAX_CANDIDATES) {
            return new ArrayList<>(result.subList(result.size() - MAX_CANDIDATES, result.size()));
        }
        return result;
    }

    /** The smallest set of candidates whose coins add up to the diff within their tolerances, or null. */
    private static @Nullable List<Hint> findFull(Diff diff, List<Hint> candidates) {
        final int n = candidates.size();
        List<Hint> best = null;
        for (int mask = 1; mask < (1 << n); mask++) {
            if (best != null && Integer.bitCount(mask) >= best.size()) {
                continue;
            }
            double sum = 0;
            double tolerance = 0;
            for (int i = 0; i < n; i++) {
                if ((mask & (1 << i)) != 0) {
                    sum += candidates.get(i).coins;
                    tolerance += candidates.get(i).tolerance;
                }
            }
            if (Math.abs(sum - diff.coins) <= tolerance + 0.0001) {
                best = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    if ((mask & (1 << i)) != 0) {
                        best.add(candidates.get(i));
                    }
                }
            }
        }
        return best;
    }

    /** Exact hints of the diff's sign that together fit inside it (oldest first). */
    private static List<Hint> findPartial(Diff diff, List<Hint> candidates) {
        final List<Hint> chosen = new ArrayList<>();
        double sum = 0;
        for (final Hint hint : candidates) {
            if (hint.tolerance != 0 || Math.signum(hint.coins) != Math.signum(diff.coins)) {
                continue;
            }
            if (Math.abs(sum + hint.coins) <= Math.abs(diff.coins)) {
                sum += hint.coins;
                chosen.add(hint);
            }
        }
        return chosen;
    }

    private static void emit(List<Change> out, Diff diff, List<Hint> used) {
        if (used.size() == 1) {
            out.add(new Change(used.get(0).reason, diff.coins));
            return;
        }
        long remaining = diff.coins;
        for (int i = 0; i < used.size(); i++) {
            final long coins = i == used.size() - 1 ? remaining : Math.round(used.get(i).coins);
            remaining -= coins;
            out.add(new Change(used.get(i).reason, coins));
        }
    }

    private static void emitPartial(List<Change> out, Diff diff, List<Hint> used) {
        long remaining = diff.coins;
        for (final Hint hint : used) {
            final long coins = Math.round(hint.coins);
            remaining -= coins;
            out.add(new Change(hint.reason, coins));
        }
        if (remaining != 0) {
            out.add(new Change(CoinReasons.OTHER, remaining));
        }
    }
}
