package de.vantrex.skysens.client.skyblock.lag;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.skyblock.lag.LagMeasurement.Boundary;
import de.vantrex.skysens.client.skyblock.lag.LagMeasurement.TimeSample;
import de.vantrex.skysens.client.util.ClientUtil;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Counts server ticks, to measure how much time a run lost to server lag (T089, T094).
 * <p>
 * <b>Tick source:</b> the game time in {@code ClientboundSetTimePacket}. The server's game time goes up by one every
 * tick and the packet comes about every 20 ticks, so the game time difference between two packets is the number of
 * ticks the server ran between them, however often the packets come. Ping packets were the tick source before (T089),
 * but Hypixel doesn't send one per tick, so they are only counted for the debug line now.
 * <p>
 * <b>Boundaries:</b> a run starts and ends with a chat line. The game time when that line arrived is interpolated
 * between the time packet just before and the one just after it ({@link Boundary#estimate()}), so only lag inside
 * those two gaps (about a second each) can be misjudged, and then only partly. At the end this means waiting for the
 * next time packet, at most {@value #END_WAIT_MS} ms; without it (or when it is from another world, e.g. a warp out) the
 * end is extrapolated from the packet before at the tick rate of the interval before that.
 * <p>
 * All arrival times are taken on the network thread, so a stutter of this client doesn't shift them: time packets by
 * {@code ServerStatsMixin}, chat packets by {@code SystemChatPacketMixin} (looked up again when the line is handled on
 * the client thread). Marks and measurements come from the client thread, hence the locking.
 */
public final class ServerTickCounter {

    @Getter
    private static final ServerTickCounter instance = new ServerTickCounter();

    /** How long the end of a run waits for the next time packet. */
    static final long END_WAIT_MS = 2000L;
    /** Recent time packets, enough to find the ones around a chat line that waited in the client's queue. */
    private static final int KEPT_SAMPLES = 32;
    /** Chat packets that arrived but weren't handled yet; more than this means some were never handled. */
    private static final int MAX_WAITING_CHAT = 256;

    private final ArrayDeque<TimeSample> samples = new ArrayDeque<>();
    private long pings;
    /** Marks waiting for the first time packet after them. */
    private final List<Mark> pending = new ArrayList<>();
    private final Map<Object, Long> chatArrivals = new IdentityHashMap<>();
    /** Network arrival of the chat packet the client thread is handling, -1 outside of one. Client thread only. */
    private long handlingChatNanos = -1;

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
        final TimeSample sample = TimeSample.next(this.samples.peekLast(), gameTime, nanos);
        this.samples.addLast(sample);
        if (this.samples.size() > KEPT_SAMPLES) {
            this.samples.removeFirst();
        }
        for (final Mark mark : this.pending) {
            mark.after = sample;
            if (mark.onAfter != null) {
                final Runnable onAfter = mark.onAfter;
                Minecraft.getInstance().execute(onAfter);
            }
        }
        this.pending.clear();
    }

    /** A system chat packet arrived (network thread). */
    public synchronized void onChatArrived(@NotNull Object packet, long nanos) {
        if (this.chatArrivals.size() >= MAX_WAITING_CHAT) {
            this.chatArrivals.clear();
        }
        this.chatArrivals.put(packet, nanos);
    }

    /** The client thread starts handling a system chat packet: marks made now use its arrival time. */
    public synchronized void onChatHandling(@NotNull Object packet) {
        final Long arrival = this.chatArrivals.remove(packet);
        this.handlingChatNanos = arrival == null ? -1 : arrival;
    }

    /** The client thread is done with the chat packet. */
    public synchronized void onChatHandled() {
        this.handlingChatNanos = -1;
    }

    /** Starts timing a run at the chat line being handled, or now (client thread). */
    public synchronized @NotNull Mark mark() {
        final boolean fromChat = this.handlingChatNanos >= 0;
        final long nanos = fromChat ? this.handlingChatNanos : System.nanoTime();
        final Mark mark = new Mark(nanos, fromChat, this.pings);
        // samples are in arrival order: the last one at or before the line, and the first one after it
        final Iterator<TimeSample> newestFirst = this.samples.descendingIterator();
        while (newestFirst.hasNext()) {
            final TimeSample sample = newestFirst.next();
            if (sample.nanos() <= nanos) {
                mark.before = sample;
                mark.previous = newestFirst.hasNext() ? newestFirst.next() : null;
                break;
            }
            mark.after = sample;
        }
        if (mark.after == null) {
            this.pending.add(mark);
        }
        return mark;
    }

    /**
     * Ends timing a run at the chat line being handled, or now (client thread). Calls {@code done} on the client
     * thread with the measurement, or null when it can't be measured, once the time packet after the end arrived or
     * after {@value #END_WAIT_MS} ms. In debug mode the result is shown (and so logged) as "[DEBUG] [lag] {label}: ...".
     */
    public void measureSince(@NotNull Mark start, @NotNull String label, @NotNull Consumer<@Nullable LagMeasurement> done) {
        final Mark end = this.mark();
        final Runnable finish = () -> {
            final Boundary from;
            final Boundary to;
            synchronized (this) {
                if (end.finished) {
                    return;
                }
                end.finished = true;
                this.pending.remove(start);
                this.pending.remove(end);
                from = start.boundary();
                to = end.boundary();
            }
            final LagMeasurement.Result result = LagMeasurement.between(from, to);
            debug(label, start, end, from, to, result);
            done.accept(result.measurement());
        };
        synchronized (this) {
            if (end.after == null) {
                end.onAfter = finish;
                SkysensClient.SCHEDULER.schedule(() -> Minecraft.getInstance().execute(finish),
                        END_WAIT_MS, TimeUnit.MILLISECONDS);
                return;
            }
        }
        finish.run();
    }

    private static void debug(String label, Mark start, Mark end, Boundary from, Boundary to,
                              LagMeasurement.Result result) {
        if (!SkysensConfig.getInstance().devCategory.debugMode) {
            return;
        }
        final long timePackets = from.before() == null || to.before() == null ? 0
                : to.before().sequence() - from.before().sequence();
        final String clocks = (start.fromChat ? "chat" : "client") + "/" + (end.fromChat ? "chat" : "client");
        final long pings = end.pings - start.pings;
        final LagMeasurement lag = result.measurement();
        final String line = lag == null
                ? String.format(Locale.ROOT, "%s: no measurement (%s), time packets %d, pings %d, clock %s",
                label, result.failure(), timePackets, pings, clocks)
                : String.format(Locale.ROOT,
                "%s: real %d ms, ticks %d (source: time packet game time), lost %d ms, boundaries %s, "
                        + "edge error <= %d ms, time packets %d, pings %d, clock %s",
                label, lag.realMillis(), lag.ticks(), lag.lostMillis(), lag.boundaries(), lag.edgeErrorMillis(),
                timePackets, pings, clocks);
        ClientUtil.sendDebug("[lag] " + line);
    }

    /** A run's start or end: the line's arrival and the time packets around it (filled in when they arrive). */
    public static final class Mark {
        private final long nanos;
        private final boolean fromChat;
        private final long pings;
        private @Nullable TimeSample previous;
        private @Nullable TimeSample before;
        private @Nullable TimeSample after;
        /** For an end: finishes the measurement once {@link #after} is known. */
        private @Nullable Runnable onAfter;
        private boolean finished;

        private Mark(long nanos, boolean fromChat, long pings) {
            this.nanos = nanos;
            this.fromChat = fromChat;
            this.pings = pings;
        }

        private Boundary boundary() {
            return new Boundary(this.nanos, this.previous, this.before, this.after);
        }
    }

}
