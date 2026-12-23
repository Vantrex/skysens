package de.vantrex.skysens.client.skyblock.lag;

import de.vantrex.skysens.client.skyblock.lag.LagMeasurement.Boundary;
import de.vantrex.skysens.client.skyblock.lag.LagMeasurement.Estimate;
import de.vantrex.skysens.client.skyblock.lag.LagMeasurement.TimeSample;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LagMeasurementTest {

    private static final long MS = 1_000_000L;

    /** Time packets 20 ticks apart from game time 5000; {@code arrivalMs[i]} is when packet i arrived. */
    private static TimeSample[] packets(long... arrivalMs) {
        final TimeSample[] samples = new TimeSample[arrivalMs.length];
        TimeSample previous = null;
        for (int i = 0; i < arrivalMs.length; i++) {
            previous = TimeSample.next(previous, 5000 + 20L * i, arrivalMs[i] * MS);
            samples[i] = previous;
        }
        return samples;
    }

    /** One packet a second, alternately {@code jitterMs} late and early. */
    private static long[] steady(int count, long jitterMs) {
        final long[] arrival = new long[count];
        for (int i = 0; i < count; i++) {
            arrival[i] = 1000L * i + (i % 2 == 0 ? jitterMs : -jitterMs);
        }
        return arrival;
    }

    /** A line that arrived at {@code atMs}, between packets i and i + 1. */
    private static Boundary at(TimeSample[] s, int i, long atMs) {
        return new Boundary(atMs * MS, s[i], i + 1 < s.length ? s[i + 1] : null);
    }

    @Test
    void interpolatesTheGameTimeBetweenTwoPackets() {
        final TimeSample[] s = packets(0, 1000);
        final Estimate estimate = at(s, 0, 250).estimate();
        assertNotNull(estimate);
        assertEquals(5005.0, estimate.gameTime(), 1e-9);
        assertEquals("interpolated", estimate.method());
        assertEquals(0, estimate.maxErrorMillis());
    }

    @Test
    void lagInsideTheGapIsTheEdgeError() {
        // 20 ticks over 3 s: 2 s of lag in this gap, spread evenly over it
        final TimeSample[] s = packets(0, 3000);
        final Estimate estimate = at(s, 0, 1500).estimate();
        assertNotNull(estimate);
        assertEquals(5010.0, estimate.gameTime(), 1e-9);
        assertEquals(2000, estimate.maxErrorMillis());
    }

    @Test
    void steadyTwentyTpsLosesNothing() {
        final TimeSample[] s = packets(steady(100, 0));
        final LagMeasurement lag = LagMeasurement.between(at(s, 2, 2300), at(s, 97, 97_800)).measurement();
        assertNotNull(lag);
        assertEquals(95_500, lag.realMillis());
        assertEquals(1910, lag.ticks());
        assertEquals(0, lag.lostMillis());
        assertEquals("interpolated/interpolated", lag.boundaries());
        assertEquals(0, lag.edgeErrorMillis());
    }

    @Test
    void lagRightAfterTheStartIsCounted() {
        // the line arrives at 2.1 s, then the server stops for 2 s before the next packet
        final long[] arrival = steady(40, 0);
        for (int i = 3; i < arrival.length; i++) {
            arrival[i] += 2000;
        }
        final TimeSample[] s = packets(arrival);
        final LagMeasurement lag = LagMeasurement.between(at(s, 2, 2100), at(s, 38, 40_500)).measurement();
        assertNotNull(lag);
        // all 2 s are inside the run; the edge gap holds them, so they are found up to the error bound
        assertTrue(Math.abs(lag.lostMillis() - 2000) <= lag.edgeErrorMillis(), "lost " + lag.lostMillis());
        assertEquals(2000, lag.edgeErrorMillis());
        assertTrue(lag.lostMillis() >= 1500, "lost " + lag.lostMillis());
    }

    @Test
    void arrivalJitterStaysBelowTheThreshold() {
        final TimeSample[] s = packets(steady(101, 150));
        final LagMeasurement lag = LagMeasurement.between(at(s, 1, 1100), at(s, 98, 98_900)).measurement();
        assertNotNull(lag);
        assertTrue(lag.lostMillis() < 1000, "lost " + lag.lostMillis());
    }

    @Test
    void aFreezeInTheMiddleIsLostTime() {
        final long[] arrival = steady(60, 0);
        for (int i = 31; i < arrival.length; i++) {
            arrival[i] += 3000;
        }
        final TimeSample[] s = packets(arrival);
        final LagMeasurement lag = LagMeasurement.between(at(s, 0, 500), at(s, 58, 61_500)).measurement();
        assertNotNull(lag);
        assertEquals(3000, lag.lostMillis());
        assertEquals(60, lag.missingTicks());
        assertEquals(0, lag.edgeErrorMillis());
        assertEquals(58_000, lag.lagFreeMillis());
    }

    @Test
    void withoutAPacketAfterTheEndItIsExtrapolated() {
        final TimeSample[] s = packets(steady(10, 0));
        final Boundary end = new Boundary(9_400 * MS, s[9], null);
        final LagMeasurement lag = LagMeasurement.between(at(s, 0, 500), end).measurement();
        assertNotNull(lag);
        assertEquals("interpolated/extrapolated-20tps", lag.boundaries());
        assertEquals(400, lag.edgeErrorMillis());
        assertEquals(0, lag.lostMillis());
    }

    @Test
    void extrapolatesAtTheRateOfTheLastInterval() {
        // the last interval ran at 10 TPS (20 ticks in 2 s); no packet after the line
        final TimeSample previous = TimeSample.next(null, 5000, 0);
        final TimeSample before = TimeSample.next(previous, 5020, 2000 * MS);
        final Estimate estimate = new Boundary(3000 * MS, previous, before, null).estimate();
        assertNotNull(estimate);
        assertEquals("extrapolated-last-rate", estimate.method());
        assertEquals(5030.0, estimate.gameTime(), 1e-9);
        assertEquals(1000, estimate.maxErrorMillis());
        // never faster than 20 TPS
        final TimeSample fast = TimeSample.next(before, 5080, 3000 * MS);
        final Estimate capped = new Boundary(3500 * MS, before, fast, null).estimate();
        assertNotNull(capped);
        assertEquals(5090.0, capped.gameTime(), 1e-9);
    }

    @Test
    void aPacketFromAnotherWorldAfterTheEndIsIgnored() {
        final TimeSample[] s = packets(steady(10, 0));
        final TimeSample otherWorld = TimeSample.next(s[9], 9_000_000L, 10_000 * MS);
        assertEquals(s[9].epoch() + 1, otherWorld.epoch());
        final Estimate estimate = new Boundary(9_500 * MS, s[9], otherWorld).estimate();
        assertNotNull(estimate);
        assertEquals("extrapolated-20tps", estimate.method());
        assertEquals(5190.0, estimate.gameTime(), 1e-9);
    }

    @Test
    void worldChangeDuringTheRunGivesNoMeasurement() {
        final TimeSample[] before = packets(steady(10, 0));
        final TimeSample a = TimeSample.next(before[9], 9_000_000L, 10_000 * MS);
        final TimeSample b = TimeSample.next(a, 9_000_020L, 11_000 * MS);
        final Boundary end = new Boundary(10_500 * MS, a, b);
        assertNull(LagMeasurement.between(at(before, 0, 500), end).measurement());
        // and a reset to a lower game time is a new world too
        assertEquals(b.epoch() + 1, TimeSample.next(b, 100L, 12_000 * MS).epoch());
    }

    @Test
    void frozenGameTimeGivesNoMeasurement() {
        TimeSample sample = TimeSample.next(null, 5000, 0);
        final TimeSample first = sample;
        sample = TimeSample.next(sample, 5000, 1000 * MS);
        final TimeSample second = sample;
        sample = TimeSample.next(sample, 5000, 2000 * MS);
        final LagMeasurement.Result result = LagMeasurement.between(new Boundary(500 * MS, first, second),
                new Boundary(2500 * MS, sample, null));
        assertNull(result.measurement());
        assertNotNull(result.failure());
    }

    @Test
    void noPacketsGiveNoMeasurement() {
        assertNull(new Boundary(0, null, null).estimate());
        final TimeSample[] s = packets(steady(3, 0));
        assertNull(LagMeasurement.between(new Boundary(0, null, null), at(s, 1, 1500)).measurement());
    }

    @Test
    void serverCatchingUpLosesNothing() {
        // 40 ticks within 1.9 s: a bit faster than 20 TPS, not a jump
        final TimeSample a = TimeSample.next(null, 5000, 0);
        final TimeSample b = TimeSample.next(a, 5040, 1900 * MS);
        assertEquals(a.epoch(), b.epoch());
        final LagMeasurement lag = LagMeasurement.between(new Boundary(0, a, b), new Boundary(1900 * MS, b, null))
                .measurement();
        assertNotNull(lag);
        assertEquals(0, lag.lostMillis());
    }

}
