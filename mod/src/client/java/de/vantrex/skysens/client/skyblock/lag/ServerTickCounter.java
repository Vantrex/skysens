package de.vantrex.skysens.client.skyblock.lag;

import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Counts server ticks, to measure how much time a run lost to server lag (T089).
 * <p>
 * <b>Tick source:</b> Hypixel sends a {@code ClientboundPingPacket} with a non-zero id once per server tick, so every
 * such packet counts as one tick (id 0 is skipped). {@code ClientboundSetTimePacket} only comes every 20
 * ticks, too coarse for a few seconds of lag, so it is only counted as a plausibility check: if far fewer pings than
 * time updates × 20 arrived, the server didn't send per-tick pings and the measurement is dropped instead of
 * reporting the whole run as lag.
 * <p>
 * Both counters are fed on the client thread by {@code ServerTickMixin} and {@code ServerStatsMixin}, in packet order
 * with the chat messages that start and end a run.
 */
public final class ServerTickCounter {

    @Getter
    private static final ServerTickCounter instance = new ServerTickCounter();

    /** Milliseconds per server tick at 20 TPS. */
    public static final long TICK_MS = 50L;
    /** Below this share of the ticks the time updates account for, per-tick pings are taken as missing. */
    private static final double MIN_PING_SHARE = 0.5;

    private long ticks;
    private long timeUpdates;

    private ServerTickCounter() {
    }

    /** A ping packet arrived (client thread). */
    public void onPing(int id) {
        if (id != 0) {
            this.ticks++;
        }
    }

    /** A time update packet arrived (client thread), every 20 server ticks. */
    public void onTimeUpdate() {
        this.timeUpdates++;
    }

    /** Starts timing a run now. */
    public @NotNull Mark mark() {
        return new Mark(System.nanoTime(), this.ticks, this.timeUpdates);
    }

    /**
     * The real time and the server ticks since {@code start}, null when the server sent no per-tick pings in that time
     * (then the tick count says nothing about lag).
     */
    public @Nullable LagMeasurement measureSince(@NotNull Mark start) {
        final long realMillis = (System.nanoTime() - start.nanos()) / 1_000_000L;
        final long ticks = this.ticks - start.ticks();
        final long timeTicks = (this.timeUpdates - start.timeUpdates()) * 20L;
        if (realMillis <= 0 || ticks <= 0 || ticks < timeTicks * MIN_PING_SHARE) {
            return null;
        }
        return new LagMeasurement(realMillis, ticks);
    }

    /** A point in time with the tick counts at that moment. */
    public record Mark(long nanos, long ticks, long timeUpdates) {
    }

}
