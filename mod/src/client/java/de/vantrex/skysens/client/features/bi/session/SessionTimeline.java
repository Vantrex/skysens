package de.vantrex.skysens.client.features.bi.session;

import java.util.ArrayList;
import java.util.List;

/**
 * The points of the live session graph: the session's profit and purse over time, sampled from the local session
 * cache. Bounded: at most {@link #MAX_POINTS} points; when full, every second point is dropped and the sampling
 * interval doubles, so the graph always covers the whole session. Pure Java (unit tested), client thread only.
 */
final class SessionTimeline {

    /** Interval of the first samples. */
    static final long SAMPLE_MS = 10_000L;
    static final int MAX_POINTS = 240;
    /** Tick gaps longer than this (a lag spike, a paused game) don't count as active time, like {@code time.active}. */
    static final long MAX_TICK_GAP_MS = 1_000L;
    /** Profit per hour is only shown after this much active time (a few seconds give silly rates). */
    static final long MIN_RATE_MS = 60_000L;

    /** One point: when, the session's profit, the purse ({@code NaN} if unknown) and the active time so far. */
    record Point(long at, double profit, double purse, long activeMs) {
    }

    private final List<Point> points = new ArrayList<>();
    private long sessionStart = Long.MIN_VALUE;
    private long interval = SAMPLE_MS;
    private long activeMs;
    private long lastTick = -1;
    private double profit;
    private double purse = Double.NaN;

    /**
     * Called every client tick on SkyBlock. {@code sessionStart}: when the cache's session started; a new value
     * starts a new timeline. {@code active}: the player is not AFK.
     */
    void tick(long now, long sessionStart, double profit, double purse, boolean active) {
        if (sessionStart != this.sessionStart) {
            reset(sessionStart);
        }
        if (lastTick >= 0 && active) {
            final long gap = now - lastTick;
            if (gap > 0 && gap <= MAX_TICK_GAP_MS) {
                activeMs += gap;
            }
        }
        lastTick = now;
        this.profit = profit;
        if (Double.isFinite(purse)) {
            this.purse = purse;
        }
        if (points.isEmpty()) {
            // the session's start is the first point, at its profit then (0, or what came before the first tick)
            points.add(new Point(Math.min(now, sessionStart), 0, this.purse, 0));
        }
        if (now - points.getLast().at() >= interval) {
            points.add(new Point(now, profit, this.purse, activeMs));
            if (points.size() > MAX_POINTS) {
                thin();
            }
        }
    }

    private void reset(long sessionStart) {
        this.sessionStart = sessionStart;
        points.clear();
        interval = SAMPLE_MS;
        activeMs = 0;
        lastTick = -1;
        profit = 0;
        purse = Double.NaN;
    }

    /** Keeps the first point and every second one after it; samples from now on are twice as far apart. */
    private void thin() {
        final List<Point> kept = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            if (i % 2 == 0 || i == points.size() - 1) {
                kept.add(points.get(i));
            }
        }
        points.clear();
        points.addAll(kept);
        interval *= 2;
    }

    /** The points so far plus the current values as the last point (copy). */
    List<Point> points(long now) {
        final List<Point> out = new ArrayList<>(points);
        if (!out.isEmpty() && now > out.getLast().at()) {
            out.add(new Point(now, profit, purse, activeMs));
        }
        return out;
    }

    double profit() {
        return profit;
    }

    /** The latest purse reading of the session, {@code NaN} if none. */
    double purse() {
        return purse;
    }

    long activeMs() {
        return activeMs;
    }

    /** Profit per active hour, {@code NaN} before {@link #MIN_RATE_MS} of active time. */
    double profitPerHour() {
        return activeMs < MIN_RATE_MS ? Double.NaN : profit / (activeMs / 3_600_000.0);
    }

    long interval() {
        return interval;
    }
}
