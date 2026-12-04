package de.vantrex.skysens.backend.progress.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** The Hypixel request budget: allowance, Hypixel's headers, pauses and backoff. */
class HypixelGateTest {

    private static final long WINDOW = 300_000;

    private final HypixelGate gate = new HypixelGate(300, WINDOW, 0.8, 1_800_000);

    @Test
    void usesAtMostTheShareOfTheLimitPerSlidingWindow() {
        assertThat(gate.allowance()).isEqualTo(240);
        for (int i = 0; i < 240; i++) {
            assertThat(gate.tryAcquire(i)).isTrue();
        }
        assertThat(gate.tryAcquire(1_000)).isFalse();
        // the first request leaves the window at WINDOW (it was sent at 0)
        assertThat(gate.waitMillis(1_000)).isEqualTo(WINDOW - 1_000);
        assertThat(gate.tryAcquire(WINDOW)).isTrue();
        assertThat(gate.tryAcquire(WINDOW)).isFalse();
        assertThat(gate.availability(WINDOW)).isEqualTo(HypixelAvailability.OK);
        assertThat(gate.millisPerRequest()).isEqualTo(1_250);
    }

    @Test
    void hypixelsLimitHeaderReplacesTheConfiguredOne() {
        gate.onHeaders(0, new RateLimitInfo(600, 599, 290));
        assertThat(gate.allowance()).isEqualTo(480);
        assertThat(gate.availability(0)).isEqualTo(HypixelAvailability.OK);
    }

    @Test
    void remainingAtTheReservePausesUntilTheReset() {
        // 300 * 0.8 = 240 for SkySens, 60 kept free: 60 remaining means the key used its share (e.g. before a restart)
        gate.onHeaders(1_000, new RateLimitInfo(300, 61, 100));
        assertThat(gate.availability(1_000)).isEqualTo(HypixelAvailability.OK);
        gate.onHeaders(1_000, new RateLimitInfo(300, 60, 100));
        assertThat(gate.availability(1_000)).isEqualTo(HypixelAvailability.THROTTLED);
        assertThat(gate.tryAcquire(100_999)).isFalse();
        assertThat(gate.waitMillis(1_000)).isEqualTo(100_000);
        assertThat(gate.tryAcquire(101_000)).isTrue();
    }

    @Test
    void throttleWithoutResetPausesAMinute() {
        gate.onThrottled(0, RateLimitInfo.NONE);
        assertThat(gate.availability(59_999)).isEqualTo(HypixelAvailability.THROTTLED);
        assertThat(gate.availability(60_000)).isEqualTo(HypixelAvailability.OK);
    }

    @Test
    void invalidKeyPausesAndWinsOverAShorterThrottle() {
        gate.onThrottled(0, new RateLimitInfo(300, 0, 10));
        gate.onKeyInvalid(0);
        assertThat(gate.availability(20_000)).isEqualTo(HypixelAvailability.KEY_INVALID);
        assertThat(gate.availability(1_800_000)).isEqualTo(HypixelAvailability.OK);
    }

    @Test
    void unreachableBacksOffDoublingUpToTenMinutesAndSuccessEndsIt() {
        gate.onUnreachable(0);
        assertThat(gate.waitMillis(0)).isEqualTo(30_000);
        gate.onUnreachable(30_000);
        assertThat(gate.waitMillis(30_000)).isEqualTo(60_000);
        for (int i = 0; i < 10; i++) {
            gate.onUnreachable(1_000_000);
        }
        assertThat(gate.waitMillis(1_000_000)).isEqualTo(600_000);
        assertThat(gate.availability(1_000_000)).isEqualTo(HypixelAvailability.DOWN);
        gate.onSuccess();
        assertThat(gate.availability(1_000_000)).isEqualTo(HypixelAvailability.OK);
        gate.onUnreachable(2_000_000);
        assertThat(gate.waitMillis(2_000_000)).isEqualTo(30_000);
    }

    @Test
    void rejectsNonsenseSettings() {
        assertThatThrownBy(() -> new HypixelGate(0, WINDOW, 0.8, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HypixelGate(300, WINDOW, 1.5, 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
