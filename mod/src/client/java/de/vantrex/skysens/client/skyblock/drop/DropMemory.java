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

    private final List<Entry> entries = new ArrayList<>();

    private static final class Entry {
        private final String id;
        private final long time;
        private int remaining;

        private Entry(String id, int remaining, long time) {
            this.id = id;
            this.remaining = remaining;
            this.time = time;
        }
    }

    /** Remembers a chat drop of {@code amount} x {@code id} at {@code now}. */
    synchronized void remember(@NotNull String id, int amount, long now) {
        if (amount > 0) {
            this.entries.add(new Entry(id, amount, now));
        }
    }

    /**
     * Uses up to {@code amount} of the remembered drops of {@code id} and returns what is left over, i.e. how many of
     * the sack entry chat didn't report. Forgets drops older than {@link #MEMORY_MS}.
     */
    synchronized int subtract(@NotNull String id, int amount, long now) {
        int left = amount;
        for (final Iterator<Entry> it = this.entries.iterator(); it.hasNext(); ) {
            final Entry entry = it.next();
            if (now - entry.time > MEMORY_MS) {
                it.remove();
            } else if (left > 0 && entry.id.equals(id)) {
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
