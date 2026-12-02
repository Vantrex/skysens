package de.vantrex.skysens.client.skyblock.mining;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The tab widget format is captured by the user; the sidebar format is from SkyHanni's and Skyblocker's sources. */
class PowderReadingsTest {

    @Test
    void tabWidget() {
        final Map<String, Long> powder = PowderReadings.fromTab(List.of("Skills:", "Mining 60: MAX", "", "Powders:",
                "Mithril: 1,234", "Gemstone: 37,670", "Glacite: 5,000", "", "Commissions:", "Mithril: 10%"));
        assertEquals(Map.of("MITHRIL", 1_234L, "GEMSTONE", 37_670L, "GLACITE", 5_000L), powder);
    }

    /** Captured by the user (2026-12). */
    @Test
    void capturedTabWidget() {
        assertEquals(Map.of("MITHRIL", 8_427_674L, "GEMSTONE", 30_528_821L, "GLACITE", 13_436_807L),
                PowderReadings.fromTab(List.of("Powders:", " Mithril: 8,427,674", " Gemstone: 30,528,821",
                        " Glacite: 13,436,807")));
    }

    @Test
    void noWidget() {
        assertTrue(PowderReadings.fromTab(List.of("Mithril: 1,234")).isEmpty());
    }

    @Test
    void sidebar() {
        assertEquals(Map.of("MITHRIL", 1_234L, "GEMSTONE", 9_999L),
                PowderReadings.fromSidebar(List.of("᠅ Mithril: 1,234", "᠅ Gemstone Powder: 9,999", "Purse: 5")));
    }

}
