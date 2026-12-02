package de.vantrex.skysens.client.skyblock.sack;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SackMessageTest {

    /**
     * Real "Added items" hover (user capture, 2026-12-03, Diana), as the tooltip showed it: the price lines under the
     * divider were added by another mod. The message was "[Sacks] +111 items, -160 items. (Last 9s.)".
     */
    static final String DIANA_ADDED = """
            Added items:
              +74 Ancient Claw (Events Sack)
              +1 Enchanted Ancient Claw (Events Sack)
              +36 Enchanted Gold Ingot (Enchanted Mining Sack)

            This message can be disabled in the settings.
            ──────────
            NPC Sell Price: 64,080.0 Coins
            Bazaar Buy Price: 66,956.4 Coins
            Bazaar Sell Price: 60,583.7 Coins""";

    @Test
    void readsTheItemLinesOnly() {
        assertEquals(List.of(
                new SackItem("Ancient Claw", 74, "Events Sack"),
                new SackItem("Enchanted Ancient Claw", 1, "Events Sack"),
                new SackItem("Enchanted Gold Ingot", 36, "Enchanted Mining Sack")), SackMessage.addedLines(DIANA_ADDED));
    }

    @Test
    void removedLinesWithThousandsSeparator() {
        assertEquals(List.of(new SackItem("Hard Stone", 19_591, "Mining Sack")),
                SackMessage.removedLines("Removed items:\n  -19,591 Hard Stone (Mining Sack)\n\nThis message can be disabled in the settings."));
    }

}
