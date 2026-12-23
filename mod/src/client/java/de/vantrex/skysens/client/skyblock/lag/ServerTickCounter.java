package de.vantrex.skysens.client.skyblock.lag;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.skyblock.lag.LagMeasurement.TimeSample;
import de.vantrex.skysens.client.util.ClientUtil;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Counts server ticks, to measure how much time a run lost to server lag (T089, T094).
 * <p>
 * <b>Tick source:</b> the game time in {@code ClientboundSetTimePacket}. The server's game time goes up by one every
 * tick and the packet comes about every 20 ticks, so the game time difference between two packets is the number of
 * ticks the server ran between them, however often the packets come. The packets' arrival times are taken on the
 * network thread, so a stutter of this client doesn't shift them. A run is measured from the first time packet after
 * its start to the last one before its end: lost time = real time between those two packets − ticks × 50 ms. Lag in the
 * up to one second before the first and after the last packet is not counted.
 * <p>
 * Ping packets ({@code ClientboundPingPacket}) were the tick source before (T089), but Hypixel doesn't send one per
 * tick, so they are only counted for the debug line now.
 * <p>
 * Time packets come from {@code ServerStatsMixin} on the network thread, pings from {@code ServerTickMixin} and marks
 * and measurements from the client thread, hence the locking.
 */
public final class ServerTickCounter {

    @Getter
    private static final ServerTickCounter instance = new ServerTickCounter();

    private @Nullable TimeSample lastSample;
    private long pings;
    /** Marks waiting for the first time packet after them. */
    private final List<Mark> pending = new ArrayList<>();

    private ServerTickCounter() {
    }

    /** A ping packet with a non-zero id arrived (client thread). Only counted for the debug line. */
    public synchronized void onPing(int id) {
        if (id != 0) {
            this.pings++;
        }
    }

    /** A time update packet arrived (network thread), {@code nanos} = {@link System#nanoTime()} on arrival. */
    public synchronized void onTimeUpdate(long gameTime, long nanos) {
        final TimeSample sample = TimeSample.next(this.lastSample, gameTime, nanos);
        this.lastSample = sample;
        for (final Mark mark : this.pending) {
            mark.startSample = sample;
        }
        this.pending.clear();
    }

    /** Starts timing a run now (client thread). */
    public synchronized @NotNull Mark mark() {
        final Mark mark = new Mark(System.nanoTime(), this.pings);
        this.pending.add(mark);
        return mark;
    }

    /**
     * The real time and the server ticks since {@code start} (client thread), null when they can't be measured. In
     * debug mode the result is shown (and so logged) as "[DEBUG] [lag] {label}: ...".
     */
    public synchronized @Nullable LagMeasurement measureSince(@NotNull Mark start, @NotNull String label) {
        final long realMillis = (System.nanoTime() - start.nanos) / 1_000_000L;
        final TimeSample end = this.lastSample;
        final LagMeasurement.Result result = end == null
                ? new LagMeasurement.Result(null, "no time packet received")
                : LagMeasurement.between(realMillis, start.startSample, end);
        this.pending.remove(start);
        debug(label, realMillis, this.pings - start.pings, start.startSample, end, result);
        return result.measurement();
    }

    private static void debug(String label, long realMillis, long pings, @Nullable TimeSample start,
                              @Nullable TimeSample end, LagMeasurement.Result result) {
        if (!SkysensConfig.getInstance().devCategory.debugMode) {
            return;
        }
        final long timePackets = start == null || end == null ? 0 : end.sequence() - start.sequence() + 1;
        final LagMeasurement lag = result.measurement();
        final String line = lag == null
                ? String.format(Locale.ROOT, "%s: real %d ms, no measurement (%s), time packets %d, pings %d",
                label, realMillis, result.failure(), timePackets, pings)
                : String.format(Locale.ROOT,
                "%s: real %d ms, window %d ms, ticks %d (source: time packet game time), lost %d ms, "
                        + "time packets %d, pings %d",
                label, realMillis, lag.windowMillis(), lag.ticks(), lag.lostMillis(), timePackets, pings);
        ClientUtil.sendDebug("[lag] " + line);
    }

    /** When a run started, and the first time packet after that (filled in when it arrives). */
    public static final class Mark {
        private final long nanos;
        private final long pings;
        private @Nullable TimeSample startSample;

        private Mark(long nanos, long pings) {
            this.nanos = nanos;
            this.pings = pings;
        }
    }

}
