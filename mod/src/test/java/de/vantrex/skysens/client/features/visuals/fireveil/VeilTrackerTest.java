package de.vantrex.skysens.client.features.visuals.fireveil;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VeilTrackerTest {

    private static final UUID ME = new UUID(0, 1);
    private static final UUID FRIEND = new UUID(0, 2);
    private static final float SPEED = VeilRules.FLAME_SPEED;
    private static final double R = VeilRules.RADIUS;

    private final VeilTracker tracker = new VeilTracker();

    /** Sends a ring of 16 flames around a point and returns how many went to {@code expected}. */
    private int ring(double cx, double cz, long now, UUID expected) {
        int hits = 0;
        for (int i = 0; i < 16; i++) {
            final double angle = 2 * Math.PI * i / 16;
            if (this.flame(cx + R * Math.cos(angle), cz + R * Math.sin(angle), now).filter(expected::equals).isPresent()) {
                hits++;
            }
        }
        return hits;
    }

    private Optional<UUID> flame(double x, double z, long now) {
        return this.tracker.match(x, 64.2, z, SPEED, now).map(VeilTracker.Caster::id);
    }

    private void me(double x, double z, long now) {
        this.tracker.observe(ME, true, x, 64, z, false, now);
    }

    private void friend(double x, double z, boolean wand, long now) {
        this.tracker.observe(FRIEND, false, x, 64, z, wand, now);
    }

    @Test
    void ownCastNeedsUseAndFlames() {
        this.me(0, 0, 0);
        assertEquals(0, this.ring(0, 0, 0, ME), "no use, not mine");
        this.tracker.ownUse(ME, 0, 64, 0, 100);
        assertFalse(this.tracker.isActive(ME, 150), "a cast without flames failed");
        assertEquals(16, this.ring(0, 0, 200, ME));
        assertTrue(this.tracker.isActive(ME, 200));
        assertTrue(this.tracker.match(R, 64.2, 0, SPEED, 210).orElseThrow().own());
    }

    @Test
    void otherPlayerHoldingTheWand() {
        this.friend(20, 0, true, 0);
        assertEquals(16, this.ring(20, 0, 50, FRIEND));
        assertTrue(this.tracker.isActive(FRIEND, 50));
        assertFalse(this.tracker.match(20 + R, 64.2, 0, SPEED, 60).orElseThrow().own());
    }

    @Test
    void wandSwappedAwayAfterTheCast() {
        this.friend(0, 0, true, 0);
        this.friend(0, 0, false, 50);
        this.tracker.expire(5_000);
        assertEquals(16, this.ring(0, 0, 5_000, FRIEND));
        // flames that keep coming carry the veil past the latch, but not forever
        for (long now = 5_200; now <= VeilRules.MAX_LATCH_MS; now += 200) {
            assertEquals(16, this.ring(0, 0, now, FRIEND), "at " + now);
        }
        assertEquals(0, this.ring(0, 0, VeilRules.MAX_LATCH_MS + 100, FRIEND));
    }

    @Test
    void veilCannotStartLongAfterTheWandWasPutAway() {
        this.friend(0, 0, true, 0);
        assertEquals(0, this.ring(0, 0, VeilRules.LATCH_MS + 1, FRIEND));
    }

    @Test
    void overlappingRingsGoToTheirCasters() {
        this.me(0, 0, 0);
        this.friend(3, 0, true, 0);
        this.tracker.ownUse(ME, 0, 64, 0, 0);
        this.ring(0, 0, 50, ME);
        this.ring(3, 0, 50, FRIEND);
        assertTrue(this.tracker.isActive(ME, 50));
        assertTrue(this.tracker.isActive(FRIEND, 50));
        // both active: everything but the flames near the two crossings is told apart
        assertTrue(this.ring(0, 0, 100, ME) >= 13);
        assertTrue(this.ring(3, 0, 100, FRIEND) >= 13);
    }

    @Test
    void idleWandHolderNextToTheCasterGetsNoVeil() {
        this.me(0, 0, 0);
        this.friend(1, 0, true, 0);
        this.tracker.ownUse(ME, 0, 64, 0, 0);
        for (long now = 50; now < 5_000; now += 100) {
            this.ring(0, 0, now, ME);
            assertFalse(this.tracker.isActive(FRIEND, now), "at " + now);
        }
        assertTrue(this.tracker.isActive(ME, 5_000));
        assertEquals(16, this.ring(0, 0, 5_000, ME));
    }

    @Test
    void failedOwnCastNextToAnActiveVeil() {
        this.me(1.5, 0, 0);
        this.friend(0, 0, true, 0);
        this.ring(0, 0, 0, FRIEND);
        this.tracker.ownUse(ME, 1.5, 64, 0, 100);
        for (long now = 150; now < 3_000; now += 100) {
            this.ring(0, 0, now, FRIEND);
            assertFalse(this.tracker.isActive(ME, now), "at " + now);
        }
        assertTrue(this.tracker.isActive(FRIEND, 3_000));
    }

    @Test
    void movingCasterMatchesAnOlderPosition() {
        this.tracker.ownUse(ME, 0, 64, 0, 0);
        for (int tick = 0; tick < 8; tick++) {
            this.me(tick * 0.6, 0, tick * 50L);
        }
        // the server still has the player where they were some ticks ago
        assertEquals(16, this.ring(1.2, 0, 400, ME));
    }

    @Test
    void flamesStartingAtTheCaster() {
        this.friend(0, 0, true, 0);
        for (int i = 0; i < 5; i++) {
            assertEquals(Optional.of(FRIEND), this.flame(0.1 * i, 0, 50));
        }
        assertTrue(this.tracker.isActive(FRIEND, 50));
    }

    @Test
    void unrelatedFlamesStayUnmatched() {
        this.friend(0, 0, true, 0);
        assertTrue(this.flame(9, 0, 0).isEmpty(), "too far away");
        assertTrue(this.tracker.match(R, 70, 0, SPEED, 0).isEmpty(), "too high");
        assertTrue(this.tracker.match(R, 64, 0, 0f, 0).isEmpty(), "other speed");
        assertTrue(this.tracker.match(R, 64, 0, 0.1f, 0).isEmpty(), "other speed");
    }

    @Test
    void oneSidedFlamesDoNotMakeAVeil() {
        this.friend(0, 0, true, 0);
        for (int i = 0; i < 50; i++) {
            this.flame(R, 0.5, 10L * i);
        }
        assertFalse(this.tracker.isActive(FRIEND, 500));
    }

    @Test
    void veilEndsWithItsFlames() {
        this.friend(0, 0, true, 0);
        this.ring(0, 0, 0, FRIEND);
        assertTrue(this.tracker.isActive(FRIEND, VeilRules.FLAME_GAP_MS));
        assertFalse(this.tracker.isActive(FRIEND, VeilRules.FLAME_GAP_MS + 1));
        this.flame(R, 0, 2_000);
        assertFalse(this.tracker.isActive(FRIEND, 2_000), "one flame does not bring it back");
    }

}
