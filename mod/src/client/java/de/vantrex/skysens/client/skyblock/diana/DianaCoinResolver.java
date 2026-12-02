package de.vantrex.skysens.client.skyblock.diana;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Decides whether the coins of "Wow! You dug out 10,000 coins!" reached the purse. A Crown of Avarice that is still
 * levelling takes the dug-out coins itself, so they are no purse gain and no profit (user, 2026-12-03).
 * <p>
 * Nothing in the chat line tells the two apart, so the purse tells: a coin line is credited as soon as the purse has
 * risen by at least that amount since the line came, and counted as consumed when it has not within {@link #WAIT_MS}.
 * When no purse reading exists the coins are credited right away (nothing says otherwise). A line that arrives while
 * an earlier one is still undecided starts from the purse the earlier one expects, so one rise is not used twice.
 * Pure, driven by {@code onCoins}/{@code onPurse}/{@code poll}, unit tested.
 */
public final class DianaCoinResolver {

    /** How long the purse gets to show a coin gain (the sidebar is updated within a second or two). */
    public static final long WAIT_MS = 3_000L;

    /** What a coin line turned out to be. */
    public record Outcome(long coins, boolean credited) {
    }

    private record Pending(long coins, long atMs, long baseline) {
    }

    private final List<Pending> pending = new ArrayList<>();
    private long purse = -1;

    /** The purse as the sidebar shows it, or -1 / not called while unknown. */
    public @NotNull List<Outcome> onPurse(long purse) {
        this.purse = purse;
        final List<Outcome> done = new ArrayList<>();
        final Iterator<Pending> iterator = this.pending.iterator();
        while (iterator.hasNext()) {
            final Pending next = iterator.next();
            if (purse - next.baseline >= next.coins) {
                done.add(new Outcome(next.coins, true));
                iterator.remove();
            }
        }
        return done;
    }

    /** A coin line of {@code coins}. Returns the outcome right away when the purse is unknown. */
    public @NotNull List<Outcome> onCoins(long coins, long nowMs) {
        if (coins <= 0) {
            return List.of();
        }
        if (this.purse < 0) {
            return List.of(new Outcome(coins, true));
        }
        long baseline = this.purse;
        for (final Pending earlier : this.pending) {
            baseline += earlier.coins;
        }
        this.pending.add(new Pending(coins, nowMs, baseline));
        return List.of();
    }

    /** Settles the lines the purse never confirmed: they were consumed. */
    public @NotNull List<Outcome> poll(long nowMs) {
        final List<Outcome> done = new ArrayList<>();
        // the oldest line is the first to time out; what it expected is no longer in front of the later ones
        while (!this.pending.isEmpty() && nowMs - this.pending.getFirst().atMs >= WAIT_MS) {
            final Pending expired = this.pending.removeFirst();
            done.add(new Outcome(expired.coins, false));
            this.pending.replaceAll(later -> new Pending(later.coins, later.atMs, later.baseline - expired.coins));
        }
        return done;
    }

    /** The purse is unknown from now on (other island, a sidebar without it). Undecided lines are credited. */
    public @NotNull List<Outcome> reset() {
        final List<Outcome> done = new ArrayList<>();
        for (final Pending next : this.pending) {
            done.add(new Outcome(next.coins, true));
        }
        this.pending.clear();
        this.purse = -1;
        return done;
    }

}
