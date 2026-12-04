package de.vantrex.skysens.client.skyblock.player;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T015. Lines from SkyHanni's CurrencyApi.kt REGEX-TEST lines, NOT captured in game: unverified in game. */
class EssenceReadingsTest {

    @Test
    void widget() {
        assertEquals(Map.of("UNDEAD", 28_439L, "CRIMSON", 12L),
                EssenceReadings.fromTab(List.of("Powders:", " Mithril: 5", "", "Essence:", " Undead: 28,439",
                        " Crimson: 12", "", "Forges:", " Forge 1: 3")));
    }

    @Test
    void shortenedAmountsAndNoWidget() {
        assertEquals(Map.of("WITHER", 1_204L), EssenceReadings.fromTab(List.of("Essence:", " Undead: 17k", " Wither: 1,204")));
        assertTrue(EssenceReadings.fromTab(List.of("Powders:", " Mithril: 5")).isEmpty());
    }
}
