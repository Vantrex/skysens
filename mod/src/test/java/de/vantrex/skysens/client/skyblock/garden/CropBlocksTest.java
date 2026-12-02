package de.vantrex.skysens.client.skyblock.garden;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CropBlocksTest {

    @Test
    void grownCropsCount() {
        assertEquals("WHEAT", CropBlocks.brokenCrop("wheat", 7, 7));
        assertEquals("NETHER_WART", CropBlocks.brokenCrop("nether_wart", 3, 3));
        assertEquals("COCOA_BEANS", CropBlocks.brokenCrop("cocoa", 2, 2));
    }

    @Test
    void youngCropsDoNot() {
        assertNull(CropBlocks.brokenCrop("wheat", 0, 7));
        assertNull(CropBlocks.brokenCrop("carrots", 6, 7));
        assertNull(CropBlocks.brokenCrop("potatoes", -1, -1));
    }

    @Test
    void blocksWithoutMaturityCountEvenWhenYoung() {
        assertEquals("SUGAR_CANE", CropBlocks.brokenCrop("sugar_cane", 3, 15));
        assertEquals("CACTUS", CropBlocks.brokenCrop("cactus", 0, 15));
        assertEquals("MELON", CropBlocks.brokenCrop("melon", -1, -1));
        assertEquals("PUMPKIN", CropBlocks.brokenCrop("pumpkin", -1, -1));
        assertEquals("MUSHROOM", CropBlocks.brokenCrop("red_mushroom", -1, -1));
        assertEquals("MUSHROOM", CropBlocks.brokenCrop("brown_mushroom", -1, -1));
    }

    @Test
    void otherBlocksAreNoCrops() {
        assertNull(CropBlocks.brokenCrop("stone", -1, -1));
        assertNull(CropBlocks.brokenCrop("dirt", -1, -1));
        assertNull(CropBlocks.brokenCrop("farmland", 0, 7));
        assertEquals("SUNFLOWER", CropBlocks.cropOf("sunflower"));
    }

}
