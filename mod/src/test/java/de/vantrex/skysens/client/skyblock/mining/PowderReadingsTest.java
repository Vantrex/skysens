package de.vantrex.skysens.client.skyblock.mining;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Formats from SkyHanni's and Skyblocker's sources (tab and sidebar are not in the user's logs). */
class PowderReadingsTest {

    @Test
    void tabWidget() {
        final Map<String, Long> powder = PowderReadings.fromTab(List.of("Skills:", "Mining 60: MAX", "", "Powders:",
                "Mithril: 1,234", "Gemstone: 37,670", "Glacite: 5,000", "", "Commissions:", "Mithril: 10%"));
        assertEquals(Map.of("MITHRIL", 1_234L, "GEMSTONE", 37_670L, "GLACITE", 5_000L), powder);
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
