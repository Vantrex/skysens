package de.vantrex.skysens.client.integration.hypixel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HypixelPriceProviderTest {

    @Test
    void netherStarIsTradedAsCorruptedNetherStar() {
        assertEquals("CORRUPTED_NETHER_STAR", HypixelPriceProvider.bazaarId("NETHER_STAR"));
        assertEquals("ENCHANTED_RED_SAND", HypixelPriceProvider.bazaarId("ENCHANTED_RED_SAND"));
    }
}
