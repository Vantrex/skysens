package de.vantrex.skysens.client.skyblock.kuudra;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T015. "KUUDRA DOWN!" is SkyHanni's KuudraApi.kt completePattern, NOT captured in game: unverified in game. */
public class KuudraRunTrackerTest {

    @Test
    void downLine() {
        assertTrue(KuudraRunTracker.matchesDown("KUUDRA DOWN!"));
        assertTrue(KuudraRunTracker.matchesDown("  KUUDRA DOWN!"));
        assertFalse(KuudraRunTracker.matchesDown("Kuudra is down"));
    }
}
