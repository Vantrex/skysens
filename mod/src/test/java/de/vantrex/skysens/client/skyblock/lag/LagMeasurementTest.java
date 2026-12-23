package de.vantrex.skysens.client.skyblock.lag;

import de.vantrex.skysens.client.skyblock.lag.LagMeasurement.TimeSample;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LagMeasurementTest {

    private static final long MS = 1_000_000L;

    /** Time packets every 20 ticks; {@code arrivalMs[i]} is when packet i arrived. */
    private static TimeSample[] packets(long startGameTime, long... arrivalMs) {
        final TimeSample[] samples = new TimeSample[arrivalMs.length];
        TimeSample previous = null;
        for (int i = 0; i < arrivalMs.length; i++) {
            previous = TimeSample.next(previous, startGameTime + 20L * i, arrivalMs[i] * MS);
            samples[i] = previous;
        }
        return samples;
    }

    private static long[] steady(int count, long jitterMs) {
        final long[] arrival = new long[count];
        for (int i = 0; i < count; i++) {
            // alternate early and late arrivals
            arrival[i] = 1000L * i + (i % 2 == 0 ? jitterMs : -jitterMs);
        }
        return arrival;
    }

    @Test
    void steadyTwentyTpsLosesNothing() {
        final TimeSample[] s = packets(5000, steady(100, 0));
        final LagMeasurement lag = LagMeasurement.between(100_000, s[0], s[99]).measurement();
        assertNotNull(lag);
        assertEquals(99 * 20, lag.ticks());
        assertEquals(0, lag.lostMillis());
        assertEquals(100_000, lag.lagFreeMillis());
    }

    @Test
    void arrivalJitterStaysBelowTheThreshold() {
        final TimeSample[] s = packets(5000, steady(101, 150));
        final LagMeasurement lag = LagMeasurement.between(100_000, s[1], s[98]).measurement();
        assertNotNull(lag);
        assertTrue(lag.lostMillis() < 1000, "lost " + lag.lostMillis());
    }

    @Test
    void aFreezeIsLostTime() {
        final long[] arrival = steady(60, 0);
        // the server stops for 3 s after packet 30: every later packet comes 3 s later
        for (int i = 31; i < arrival.length; i++) {
            arrival[i] += 3000;
        }
        final TimeSample[] s = packets(5000, arrival);
        final LagMeasurement lag = LagMeasurement.between(63_000, s[0], s[59]).measurement();
        assertNotNull(lag);
        assertEquals(3000, lag.lostMillis());
        assertEquals(60, lag.missingTicks());
        assertEquals(60_000, lag.lagFreeMillis());
    }

    @Test
    void worldChangeGivesNoMeasurement() {
        final TimeSample[] before = packets(5000, steady(10, 0));
        // another world: game time far ahead
        final TimeSample after = TimeSample.next(before[9], 9_000_000L, 10_000 * MS);
        assertEquals(before[9].epoch() + 1, after.epoch());
        assertNull(LagMeasurement.between(11_000, before[0], after).measurement());
        // and back to a lower game time
        final TimeSample back = TimeSample.next(after, 100L, 11_000 * MS);
        assertEquals(after.epoch() + 1, back.epoch());
    }

    @Test
    void frozenGameTimeGivesNoMeasurement() {
        TimeSample sample = TimeSample.next(null, 5000, 0);
        final TimeSample first = sample;
        for (int i = 1; i <= 10; i++) {
            sample = TimeSample.next(sample, 5000, i * 1000L * MS);
        }
        final LagMeasurement.Result result = LagMeasurement.between(10_000, first, sample);
        assertNull(result.measurement());
        assertNotNull(result.failure());
    }

    @Test
    void missingStartOrSinglePacketGivesNoMeasurement() {
        final TimeSample[] s = packets(5000, steady(3, 0));
        assertNull(LagMeasurement.between(3000, null, s[2]).measurement());
        assertNull(LagMeasurement.between(3000, s[2], s[2]).measurement());
    }

    @Test
    void serverCatchingUpLosesNothing() {
        // 40 ticks arrived within 1.9 s: a bit faster than 20 TPS, not a jump
        final TimeSample a = TimeSample.next(null, 5000, 0);
        final TimeSample b = TimeSample.next(a, 5040, 1900 * MS);
        assertEquals(a.epoch(), b.epoch());
        final LagMeasurement lag = LagMeasurement.between(2000, a, b).measurement();
        assertNotNull(lag);
        assertEquals(0, lag.lostMillis());
    }

}
