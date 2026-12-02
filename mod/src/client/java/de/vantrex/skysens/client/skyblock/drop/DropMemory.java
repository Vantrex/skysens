package de.vantrex.skysens.client.skyblock.drop;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The drops chat already reported, kept for a while so the "[Sacks]" summary that lists the same item isn't counted
 * a second time: the chat line wins, the sack entry is used up by it. Keyed by item id (see {@link DropItemIds}).
 * Pure; the caller passes the time.
 */
final class DropMemory {

    /**
     * How long a chat drop waits for its sack entry. Hypixel sums up at most 30 s per summary ("(Last 30s.)") and
     * sends it right after, so a minute is enough.
     */
    static final long MEMORY_MS = 60_000L;
    /**
     * Slack around a summary's window for {@link #rememberInWindow window-bound} drops: chat line and sack
     * bookkeeping are not exactly in step.
     */
    static final long WINDOW_SLACK_MS = 3_000L;

    private final List<Entry> entries = new ArrayList<>();

    private static final class Entry {
        private final String id;
        private final long time;
        private final boolean windowBound;
        private int remaining;

        private Entry(String id, int remaining, long time, boolean windowBound) {
            this.id = id;
            this.remaining = remaining;
            this.time = time;
            this.windowBound = windowBound;
        }
    }

    /** Remembers a chat drop of {@code amount} x {@code id} at {@code now}. */
    synchronized void remember(@NotNull String id, int amount, long now) {
        if (amount > 0) {
            this.entries.add(new Entry(id, amount, now, false));
        }
    }

    /**
     * Remembers a drop that may or may not go into a sack (reward block items, pest drops, Pristine gems; not verified
     * yet): it only uses up an entry of a summary whose window (plus {@link #WINDOW_SLACK_MS}) contains it, so the
     * same item mined later is never eaten by it.
     */
    synchronized void rememberInWindow(@NotNull String id, int amount, long now) {
        if (amount > 0) {
            this.entries.add(new Entry(id, amount, now, true));
        }
    }

    /**
     * Uses up to {@code amount} of the remembered drops of {@code id} and returns what is left over, i.e. how many of
     * the sack entry chat didn't report. Forgets drops older than {@link #MEMORY_MS}.
     */
    synchronized int subtract(@NotNull String id, int amount, long now) {
        return this.subtract(id, amount, now, Long.MAX_VALUE / 2);
    }

    /** As {@link #subtract(String, int, long)} for a summary covering the last {@code windowMs}. */
    synchronized int subtract(@NotNull String id, int amount, long now, long windowMs) {
        int left = amount;
        for (final Iterator<Entry> it = this.entries.iterator(); it.hasNext(); ) {
            final Entry entry = it.next();
            if (now - entry.time > MEMORY_MS) {
                it.remove();
            } else if (left > 0 && entry.id.equals(id)
                    && (!entry.windowBound || entry.time >= now - windowMs - WINDOW_SLACK_MS)) {
                final int used = Math.min(left, entry.remaining);
                entry.remaining -= used;
                left -= used;
                if (entry.remaining <= 0) {
                    it.remove();
                }
            }
        }
        return left;
    }

}
