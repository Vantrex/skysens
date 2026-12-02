package de.vantrex.skysens.client.features.ghost;

import de.vantrex.skysens.shared.bi.event.CoinReasons;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Formats from SkyHanni's GhostTracker (tab lines and this chat line are not in the user's logs). */
class GhostTest {

    @Test
    void bestiaryKills() {
        assertEquals(71_893, GhostBestiary.kills(List.of("Bestiary:", "Ghost 13: 71,893/100,000", "Goblin 20: MAX")));
        assertEquals(1_234, GhostBestiary.kills(List.of("Ghost XIII: 1,234/5k")));
        assertEquals(GhostBestiary.MAX, GhostBestiary.kills(List.of("Bestiary:", "Ghost 25: MAX")));
        assertEquals(GhostBestiary.ABSENT, GhostBestiary.kills(List.of("Bestiary:", "Goblin 20: 5/10")));
    }

    @Test
    void ghostCoins() {
        assertTrue(GhostTrackerFeature.isGhostCoins(CoinReasons.OTHER, 1_200));
        assertFalse(GhostTrackerFeature.isGhostCoins(CoinReasons.OTHER, 1_000_000));
        assertFalse(GhostTrackerFeature.isGhostCoins(CoinReasons.OTHER, -500));
        assertFalse(GhostTrackerFeature.isGhostCoins(CoinReasons.NPC_SELL, 1_200));
    }

    @Test
    void bagOfCash() {
        assertTrue(GhostTrackerFeature.BAG_OF_CASH.matcher("The ghost's death materialized 1,000,000 coins from the mists!").matches());
    }

}
