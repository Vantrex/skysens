package de.vantrex.skysens.client.skyblock.gemstone;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GemstoneSackLoreTest {

    @Test
    void readsTheQualityLines() {
        final GemstoneSackLore.Stock stock = GemstoneSackLore.read("ROUGH_RUBY_GEM",
                List.of("Stored: 1,500,000/17.9M", "", "Rough: 1,234,567 (1,234,567)", "Flawed: 12 (960)", "Fine: 3 (19,200)"));
        assertEquals(new GemstoneSackLore.Stock("RUBY", 1_234_567, 12, 3), stock);
    }

    @Test
    void missingQualitiesAreZero() {
        assertEquals(new GemstoneSackLore.Stock("JADE", 5, 0, 0),
                GemstoneSackLore.read("ROUGH_JADE_GEM", List.of("Rough: 5 (5)")));
    }

    @Test
    void anInventoryGemHasNoQualityLines() {
        assertNull(GemstoneSackLore.read("ROUGH_RUBY_GEM", List.of("Collection Item", "UNCOMMON GEMSTONE")));
    }

    @Test
    void otherIdsAreNoGemTypes() {
        assertNull(GemstoneSackLore.read("FLAWED_RUBY_GEM", List.of("Rough: 5 (5)")));
        assertNull(GemstoneSackLore.read(null, List.of("Rough: 5 (5)")));
        assertEquals("AQUAMARINE", GemstoneSackLore.gem("ROUGH_AQUAMARINE_GEM"));
    }

    @Test
    void readsLinesAsStrippedFromTheDump() {
        // "Gemstones Sack" dump of 2026-12-08, Jade slot
        assertEquals(new GemstoneSackLore.Stock("JADE", 2, 8, 0), GemstoneSackLore.read("ROUGH_JADE_GEM",
                List.of("Gemstones", "", "Rough: 2 (2)", "Flawed: 8 (640)", "Fine: 0 (0)", "", "Stored: 642/17.9M")));
    }

}
