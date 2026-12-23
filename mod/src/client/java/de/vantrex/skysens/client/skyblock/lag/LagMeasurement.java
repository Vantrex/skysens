package de.vantrex.skysens.client.skyblock.lag;

/**
 * Real time and counted server ticks of a run (see {@link ServerTickCounter}). At 20 TPS every tick is 50 ms, so the
 * time lost to lag is the real time minus ticks × 50 ms. Pure.
 *
 * @param realMillis wall-clock time of the run on this client
 * @param ticks      server ticks counted in that time
 */
public record LagMeasurement(long realMillis, long ticks) {

    /** Real time the server spent beyond its ticks, never negative. */
    public long lostMillis() {
        return Math.max(0L, this.realMillis - this.ticks * ServerTickCounter.TICK_MS);
    }

    /** Ticks the server should have run in the real time but didn't. */
    public long missingTicks() {
        return Math.max(0L, Math.round((double) this.realMillis / ServerTickCounter.TICK_MS) - this.ticks);
    }

    /** The run's time at a steady 20 TPS. */
    public long lagFreeMillis() {
        return this.realMillis - this.lostMillis();
    }

}
