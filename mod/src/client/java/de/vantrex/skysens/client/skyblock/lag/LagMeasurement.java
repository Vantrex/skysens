package de.vantrex.skysens.client.skyblock.lag;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Real time and server ticks of a run (see {@link ServerTickCounter}). At 20 TPS every tick is 50 ms, so the time lost
 * to lag is the real time minus ticks × 50 ms. Pure.
 *
 * @param realMillis      real time from the run's start line to its end line (their arrival on the network thread)
 * @param ticks           server ticks in that time, rounded
 * @param lostMillis      real time the server spent beyond its ticks, never negative
 * @param boundaries      how the game time at the start and the end was found, e.g. "interpolated/interpolated"
 * @param edgeErrorMillis at most this much of {@code lostMillis} may be wrong: the lag inside the time packet gaps
 *                        around the start and the end, which the estimate splits evenly over the gap
 * @param endNanos        arrival of the end line ({@link System#nanoTime()}), to time the report from
 */
public record LagMeasurement(long realMillis, long ticks, long lostMillis, @NotNull String boundaries,
                             long edgeErrorMillis, long endNanos) {

    /** Milliseconds per server tick at 20 TPS. */
    public static final long TICK_MS = 50L;
    /**
     * A new world's game time is unrelated to the old one's. More ticks than this beyond the real time between two
     * time packets means the game time jumped (world change), not that the server ran faster.
     */
    static final long MAX_EXTRA_TICKS = 100L;

    /** Ticks the server should have run in the real time but didn't. */
    public long missingTicks() {
        return Math.round((double) this.lostMillis / TICK_MS);
    }

    /** The run's time at a steady 20 TPS. */
    public long lagFreeMillis() {
        return Math.max(0L, this.realMillis - this.lostMillis);
    }

    /** The measurement from the {@code start} boundary to the {@code end} boundary, or why there is none. */
    public static @NotNull Result between(@NotNull Boundary start, @NotNull Boundary end) {
        final Estimate from = start.estimate();
        if (from == null) {
            return Result.failed("no usable time packets around the start");
        }
        final Estimate to = end.estimate();
        if (to == null) {
            return Result.failed("no usable time packets around the end");
        }
        if (from.epoch() != to.epoch()) {
            return Result.failed("world changed during the run");
        }
        final double realMillis = (end.nanos() - start.nanos()) / 1e6;
        final double ticks = to.gameTime() - from.gameTime();
        if (realMillis <= 0) {
            return Result.failed("the end is not after the start");
        }
        if (ticks <= 0) {
            return Result.failed("game time did not advance");
        }
        if (ticks > realMillis / TICK_MS + MAX_EXTRA_TICKS) {
            return Result.failed("game time jumped (" + Math.round(ticks) + " ticks in " + Math.round(realMillis) + " ms)");
        }
        final long lost = Math.max(0L, Math.round(realMillis - ticks * TICK_MS));
        return new Result(new LagMeasurement(Math.round(realMillis), Math.round(ticks), lost,
                from.method() + "/" + to.method(), from.maxErrorMillis() + to.maxErrorMillis(), end.nanos()), null);
    }

    /**
     * A time packet: the server's game time (one per tick) and when it arrived on the network thread.
     *
     * @param sequence counts the time packets, to tell two samples apart
     * @param epoch    changes when the game time is not continuous with the previous packet (another world)
     */
    public record TimeSample(long gameTime, long nanos, long sequence, long epoch) {

        /** The next sample after {@code previous} (null for the first), in a new epoch if the game time jumped. */
        public static @NotNull TimeSample next(@Nullable TimeSample previous, long gameTime, long nanos) {
            if (previous == null) {
                return new TimeSample(gameTime, nanos, 0L, 0L);
            }
            final long ticks = gameTime - previous.gameTime();
            final long elapsedMillis = (nanos - previous.nanos()) / 1_000_000L;
            final boolean continuous = ticks >= 0 && ticks <= elapsedMillis / TICK_MS + MAX_EXTRA_TICKS;
            return new TimeSample(gameTime, nanos, previous.sequence() + 1,
                    continuous ? previous.epoch() : previous.epoch() + 1);
        }
    }

    /**
     * The start or end of a run: when its chat line arrived, and the time packets just before and just after it.
     *
     * @param nanos    arrival of the line ({@link System#nanoTime()})
     * @param previous the time packet before {@code before}, for the tick rate when extrapolating; null if unknown
     * @param before   the last time packet that arrived at or before {@code nanos}, null if none is known
     * @param after    the first time packet that arrived after {@code nanos}, null if none came (in time)
     */
    public record Boundary(long nanos, @Nullable TimeSample previous, @Nullable TimeSample before,
                           @Nullable TimeSample after) {

        public Boundary(long nanos, @Nullable TimeSample before, @Nullable TimeSample after) {
            this(nanos, null, before, after);
        }

        /**
         * The server's game time when the line arrived, null if it can't be told.
         * <ul>
         *   <li>Both packets (same world): linear interpolation between them. Lag inside the gap is spread evenly
         *   over it, so the error is at most the gap's lag (gap time − its ticks × 50 ms).</li>
         *   <li>Only the packet before (none after in time, or it is from another world): extrapolated from it at
         *   the tick rate between {@code previous} and {@code before} (at most 20 TPS), else at 20 TPS. Lag between it
         *   and the line that this rate doesn't show is missed, at most the time between them.</li>
         *   <li>Only the packet after: extrapolated back at 20 TPS.</li>
         * </ul>
         */
        public @Nullable Estimate estimate() {
            final TimeSample before = this.before;
            final TimeSample after = this.after != null && (before == null || this.after.epoch() == before.epoch())
                    ? this.after : null;
            if (before != null && after != null) {
                final long gapNanos = after.nanos() - before.nanos();
                final long gapTicks = after.gameTime() - before.gameTime();
                if (gapNanos <= 0 || gapTicks <= 0) {
                    return null;
                }
                final double fraction = Math.clamp((double) (this.nanos - before.nanos()) / gapNanos, 0.0, 1.0);
                final long gapLag = Math.max(0L, Math.round(gapNanos / 1e6 - gapTicks * TICK_MS));
                return new Estimate(before.gameTime() + gapTicks * fraction, before.epoch(), "interpolated", gapLag);
            }
            if (before != null) {
                final double sinceMillis = Math.max(0L, this.nanos - before.nanos()) / 1e6;
                final Double rate = ticksPerMilli(this.previous, before);
                return new Estimate(before.gameTime() + sinceMillis * (rate == null ? 1.0 / TICK_MS : rate),
                        before.epoch(), rate == null ? "extrapolated-20tps" : "extrapolated-last-rate",
                        Math.round(sinceMillis));
            }
            if (after != null) {
                final double untilMillis = Math.max(0L, after.nanos() - this.nanos) / 1e6;
                return new Estimate(after.gameTime() - untilMillis / TICK_MS, after.epoch(), "extrapolated-20tps",
                        Math.round(untilMillis));
            }
            return null;
        }

        /** Ticks per millisecond between two packets of one world, at most 20 TPS; null if unknown. */
        private static @Nullable Double ticksPerMilli(@Nullable TimeSample previous, TimeSample before) {
            if (previous == null || previous.epoch() != before.epoch() || before.nanos() <= previous.nanos()
                    || before.gameTime() <= previous.gameTime()) {
                return null;
            }
            final double rate = (before.gameTime() - previous.gameTime()) / ((before.nanos() - previous.nanos()) / 1e6);
            return Math.min(rate, 1.0 / TICK_MS);
        }
    }

    /** The game time at a boundary, how it was found and how far off the lost time may be because of it. */
    public record Estimate(double gameTime, long epoch, @NotNull String method, long maxErrorMillis) {
    }

    /** A measurement, or the reason there is none (for the debug log). */
    public record Result(@Nullable LagMeasurement measurement, @Nullable String failure) {

        static @NotNull Result failed(@NotNull String reason) {
            return new Result(null, reason);
        }
    }

}
