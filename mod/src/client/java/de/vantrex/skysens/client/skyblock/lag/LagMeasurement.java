package de.vantrex.skysens.client.skyblock.lag;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Real time and server ticks of a run (see {@link ServerTickCounter}). At 20 TPS every tick is 50 ms, so the time lost
 * to lag is the real time the ticks were measured over minus ticks × 50 ms. Pure.
 *
 * @param realMillis   wall-clock time of the run on this client (start line to end line)
 * @param windowMillis real time between the two time packets the ticks were counted between, inside the run
 * @param ticks        server ticks in that window
 */
public record LagMeasurement(long realMillis, long windowMillis, long ticks) {

    /** Milliseconds per server tick at 20 TPS. */
    public static final long TICK_MS = 50L;
    /**
     * A new world's game time is unrelated to the old one's. More ticks than this beyond the real time between two
     * time packets means the game time jumped (world change), not that the server ran faster.
     */
    static final long MAX_EXTRA_TICKS = 100L;

    /** Real time the server spent beyond its ticks, never negative. */
    public long lostMillis() {
        return Math.max(0L, this.windowMillis - this.ticks * TICK_MS);
    }

    /** Ticks the server should have run in the window but didn't. */
    public long missingTicks() {
        return Math.max(0L, Math.round((double) this.windowMillis / TICK_MS) - this.ticks);
    }

    /** The run's time at a steady 20 TPS. */
    public long lagFreeMillis() {
        return Math.max(0L, this.realMillis - this.lostMillis());
    }

    /**
     * The measurement between two time packets, or why there is none.
     *
     * @param realMillis the run's wall-clock time
     * @param start      the first time packet after the run started, null if none came
     * @param end        the last time packet before the run ended
     */
    public static @NotNull Result between(long realMillis, @Nullable TimeSample start, @NotNull TimeSample end) {
        if (start == null) {
            return Result.failed("no time packet since the run start");
        }
        if (start.epoch() != end.epoch()) {
            return Result.failed("world changed during the run");
        }
        final long windowMillis = (end.nanos() - start.nanos()) / 1_000_000L;
        final long ticks = end.gameTime() - start.gameTime();
        if (windowMillis <= 0 || end.sequence() <= start.sequence()) {
            return Result.failed("fewer than two time packets in the run");
        }
        if (ticks <= 0) {
            return Result.failed("game time did not advance (" + ticks + " ticks)");
        }
        if (ticks > windowMillis / TICK_MS + MAX_EXTRA_TICKS) {
            return Result.failed("game time jumped (" + ticks + " ticks in " + windowMillis + " ms)");
        }
        return new Result(new LagMeasurement(realMillis, windowMillis, ticks), null);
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

    /** A measurement, or the reason there is none (for the debug log). */
    public record Result(@Nullable LagMeasurement measurement, @Nullable String failure) {

        static @NotNull Result failed(@NotNull String reason) {
            return new Result(null, reason);
        }
    }

}
