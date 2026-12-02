package de.vantrex.skysens.client.features.dungeon;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Lines from the user's logs (BEDROCK and PAID chest rewards, colours stripped). */
class ChestEssenceTest {

    @Test
    void parsesDungeonAndKuudraEssence() {
        assertEquals(new ChestEssence("WITHER", 91), ChestEssence.parse("Wither Essence x91"));
        assertEquals(new ChestEssence("UNDEAD", 120), ChestEssence.parse("Undead Essence x120"));
        assertEquals(new ChestEssence("CRIMSON", 500), ChestEssence.parse("Crimson Essence x500"));
        assertEquals("ESSENCE_CRIMSON", ChestEssence.parse("Crimson Essence x500").priceId());
        assertEquals(new ChestEssence("WITHER", 1234), ChestEssence.parse("Wither Essence x1,234"));
        assertNull(ChestEssence.parse("Kuudra Teeth x2"));
        assertNull(ChestEssence.parse("Wither Essence"));
    }

    @Test
    void summarisesAChest() {
        assertEquals("WITHER:91,UNDEAD:120", ChestEssence.summarise(List.of(
                "Fourth Master Star", "Enchanted Book (Last Stand II)", "Wither Essence x91", "Undead Essence x120")));
        assertEquals("CRIMSON:500", ChestEssence.summarise(List.of("Hollow Wand", "Crimson Essence x500", "Kraken Shard")));
        assertNull(ChestEssence.summarise(List.of("Hollow Wand")));
    }
}
