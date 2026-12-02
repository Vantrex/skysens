package de.vantrex.skysens.client.skyblock.fishing;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FishingActivityTest {

    @AfterEach
    void reset() {
        FishingActivity.reset();
    }

    @Test
    void inactiveBeforeAnyLine() {
        assertFalse(FishingActivity.isActive(1_000_000L));
    }

    @Test
    void activeForTheWindowAfterALine() {
        FishingActivity.touch(1_000_000L);
        assertTrue(FishingActivity.isActive(1_000_000L + FishingActivity.WINDOW_MS));
        assertFalse(FishingActivity.isActive(1_000_000L + FishingActivity.WINDOW_MS + 1));
    }

    @Test
    void anotherLineExtendsIt() {
        FishingActivity.touch(1_000_000L);
        FishingActivity.touch(1_100_000L);
        assertTrue(FishingActivity.isActive(1_100_000L + FishingActivity.WINDOW_MS));
    }

}
