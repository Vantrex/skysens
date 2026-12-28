package de.vantrex.skysens.client.features.chatfilter;

import java.util.ArrayList;
import java.util.List;

/**
 * The lines of the drop feed, in two blocks. On top one line per item: a drop of an item that is already listed adds to
 * its line, which keeps its place; a line disappears once its item hasn't dropped for the feed duration. A new item on a
 * full block takes the place of the line whose last drop is the oldest. Below them one line per proc (Pristine, Compact), newest
 * first, which never adds up; a new proc on a full block pushes out the oldest. The two blocks don't affect each other.
 * Times are passed in, no Minecraft types.
 */
final class DropFeed<N> {

    /** Of each of the two blocks. */
    static final int MAX_LINES = 5;

    /**
     * One line and when its item dropped last. {@code prefix} is what a proc line starts with ("PRISTINE!", "COMPACT!"), null for a
     * line that adds up an item.
     */
    record Line<N>(String id, DropTally<N> tally, long lastDropMs, N prefix) {
    }

    private final List<Line<N>> lines = new ArrayList<>();
    private final List<Line<N>> procs = new ArrayList<>();

    void add(String id, N name, long amount, double coins, long now, long durationMs) {
        this.prune(now, durationMs);
        for (int i = 0; i < this.lines.size(); i++) {
            final Line<N> line = this.lines.get(i);
            if (line.id().equals(id)) {
                this.lines.set(i, new Line<>(id, line.tally().plus(amount, coins), now, null));
                return;
            }
        }
        final Line<N> added = new Line<>(id, new DropTally<>(name, amount, coins), now, null);
        if (this.lines.size() < MAX_LINES) {
            this.lines.add(added);
            return;
        }
        int oldest = 0;
        for (int i = 1; i < this.lines.size(); i++) {
            if (this.lines.get(i).lastDropMs() < this.lines.get(oldest).lastDropMs()) {
                oldest = i;
            }
        }
        this.lines.set(oldest, added);
    }

    void addProc(N prefix, String id, N name, long amount, double coins, long now, long durationMs) {
        this.prune(now, durationMs);
        this.procs.addFirst(new Line<>(id, new DropTally<>(name, amount, coins), now, prefix));
        if (this.procs.size() > MAX_LINES) {
            this.procs.removeLast();
        }
    }

    /** The lines still to be shown, top first. */
    List<Line<N>> lines(long now, long durationMs) {
        this.prune(now, durationMs);
        final List<Line<N>> all = new ArrayList<>(this.lines);
        all.addAll(this.procs);
        return all;
    }

    void clear() {
        this.lines.clear();
        this.procs.clear();
    }

    private void prune(long now, long durationMs) {
        this.lines.removeIf(line -> now - line.lastDropMs() >= durationMs);
        this.procs.removeIf(line -> now - line.lastDropMs() >= durationMs);
    }

}
