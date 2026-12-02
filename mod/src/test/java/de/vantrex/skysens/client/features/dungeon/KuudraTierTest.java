package de.vantrex.skysens.client.features.dungeon;

import de.vantrex.skysens.client.skyblock.drop.ChatDropParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KuudraTierTest {

    @Test
    void keyNamesGiveTheTier() {
        assertEquals(KuudraTier.FIERY, KuudraTier.ofKey("Fiery Kuudra Key"));
        assertEquals("KUUDRA_T4", KuudraTier.ofKey("Fiery Kuudra Key").biKey());
        assertEquals("KUUDRA_T5", KuudraTier.ofKey("Infernal Kuudra Key").biKey());
        assertEquals("KUUDRA_INFERNAL_TIER_KEY", KuudraTier.INFERNAL.keyId());
        assertEquals("KUUDRA_TIER_KEY", KuudraTier.BASIC.keyId());
        assertNull(KuudraTier.ofKey("Dungeon Chest Key"));
    }

    @Test
    void enteredLineOnlyCountsForThePlayer() {
        assertEquals(KuudraTier.INFERNAL,
                KuudraTier.ofEnteredLine("[MVP++] Vantrex entered Kuudra's Hollow, Infernal Tier!", "Vantrex"));
        assertEquals(KuudraTier.BURNING, KuudraTier.ofEnteredLine("Vantrex entered Kuudra's Hollow, Burning Tier!", "vantrex"));
        assertNull(KuudraTier.ofEnteredLine("[MVP+] Miximum entered Kuudra's Hollow, Burning Tier!", "Vantrex"));
    }

    /** Chest rewards are valued by the chest feature only; none of its lines may become an ItemDropEvent as well. */
    @Test
    void chestRewardLinesAreNotDrops() {
        for (final String line : new String[]{
                "PAID CHEST REWARDS", "  Hollow Wand", "  Crimson Essence x500", "  Kuudra Teeth x2", "  Kraken Shard",
                "  Enchanted Book (Hardened Vitality III)", "  RARE REWARD! Recombobulator 3000",
                "BEDROCK CHEST REWARDS", "  Undead Essence x102"}) {
            assertTrue(ChatDropParser.parse(line).isEmpty(), line);
        }
    }
}
