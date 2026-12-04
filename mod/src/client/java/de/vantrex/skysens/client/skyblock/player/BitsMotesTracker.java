package de.vantrex.skysens.client.skyblock.player;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.skyblock.event.BitsBalanceEvent;
import de.vantrex.skysens.client.skyblock.event.LocationChangeEvent;
import de.vantrex.skysens.client.skyblock.event.MotesBalanceEvent;
import de.vantrex.skysens.client.skyblock.event.ProfileChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.util.ScoreboardUtil;
import lombok.Getter;

import java.util.List;
import java.util.OptionalLong;

/**
 * Reads Bits and Motes from the sidebar ({@link BitsMotesParser}) and fires {@link BitsBalanceEvent} /
 * {@link MotesBalanceEvent}: on the first reading after joining, an island or profile change, and for a changed value
 * at most once a minute (the same cadence as {@code coins.purse}). Read-only. Always active.
 */
public final class BitsMotesTracker implements AfterTickFeature {

    @Getter
    private static final BitsMotesTracker instance = new BitsMotesTracker();

    private static final int READ_INTERVAL_TICKS = 20;
    static final long MIN_INTERVAL_MS = 60_000L;

    private final Gauge bits = new Gauge();
    private final Gauge motes = new Gauge();
    private int ticks;

    private BitsMotesTracker() {
        final EventListenerRegistry registry = EventListenerRegistry.REGISTRY;
        registry.registerListener(event -> this.reset(), SkyblockJoinEvent.class);
        registry.registerListener(event -> this.reset(), SkyblockQuitEvent.class);
        registry.registerListener(event -> this.reset(), LocationChangeEvent.class);
        registry.registerListener(event -> this.reset(), ProfileChangeEvent.class);
    }

    private void reset() {
        this.bits.reset();
        this.motes.reset();
    }

    @Override
    public void afterTick() {
        if (++this.ticks % READ_INTERVAL_TICKS != 0 || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final List<String> lines = ScoreboardUtil.getSidebarLines();
        if (lines.isEmpty()) {
            return;
        }
        final long now = System.currentTimeMillis();
        final OptionalLong bitsNow = BitsMotesParser.parseBits(lines);
        if (bitsNow.isPresent() && this.bits.accept(bitsNow.getAsLong(), now)) {
            EventListenerRegistry.REGISTRY.fireEvent(new BitsBalanceEvent(bitsNow.getAsLong()));
        }
        final OptionalLong motesNow = BitsMotesParser.parseMotes(lines);
        if (motesNow.isPresent() && this.motes.accept(motesNow.getAsLong(), now)) {
            EventListenerRegistry.REGISTRY.fireEvent(new MotesBalanceEvent(motesNow.getAsLong()));
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }

    /** Decides when a reading is worth an event: the first one, then changes at most once per {@link #MIN_INTERVAL_MS}. */
    static final class Gauge {

        private boolean seen;
        private long lastValue;
        private long lastAt;

        void reset() {
            this.seen = false;
        }

        boolean accept(long value, long now) {
            if (this.seen && (value == this.lastValue || now - this.lastAt < MIN_INTERVAL_MS)) {
                return false;
            }
            this.seen = true;
            this.lastValue = value;
            this.lastAt = now;
            return true;
        }
    }
}
