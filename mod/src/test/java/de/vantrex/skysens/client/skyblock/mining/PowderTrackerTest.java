package de.vantrex.skysens.client.skyblock.mining;

import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PowderTrackerTest {

    @Test
    void unknownLocationIsNoMiningIsland() {
        assertFalse(PowderTracker.isMiningIsland(null));
    }

    @Test
    void onlyMiningIslandsCount() {
        assertTrue(PowderTracker.isMiningIsland(SkyblockLocationEnum.DWARVEN_MINES));
        assertTrue(PowderTracker.isMiningIsland(SkyblockLocationEnum.CRYSTAL_HOLLOWS));
        assertTrue(PowderTracker.isMiningIsland(SkyblockLocationEnum.MINESHAFT));
        assertFalse(PowderTracker.isMiningIsland(SkyblockLocationEnum.HUB));
    }

}
