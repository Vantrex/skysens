package de.vantrex.skysens.client.skyblock.crimson;

import de.vantrex.skysens.client.features.dungeon.KuudraTier;
import de.vantrex.skysens.client.skyblock.pet.PetRarity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CrimsonBonusesTest {

    @Test
    void readsTheReputationWidget() {
        // SkyHanni's WRAPPED-REGEX-TEST: " 19,130"
        final CrimsonBonuses.Reputation rep = CrimsonBonuses.parseReputation(
                List.of("Profile: Lemon", "Barbarian Reputation:", "19,130", "Faction Quests:"));
        assertEquals(new CrimsonBonuses.Reputation("Barbarian", 19130), rep);
        assertNull(CrimsonBonuses.parseReputation(List.of("Mage Reputation:", "Faction Quests:")));
        assertNull(CrimsonBonuses.parseReputation(List.of("Pet: Wolf")));
    }

    @Test
    void emissaryDiscountSteps() {
        assertEquals(0, CrimsonBonuses.emissaryDiscount(0));
        assertEquals(0, CrimsonBonuses.emissaryDiscount(1000));
        assertEquals(0.05, CrimsonBonuses.emissaryDiscount(1001));
        assertEquals(0.10, CrimsonBonuses.emissaryDiscount(5000));
        assertEquals(0.15, CrimsonBonuses.emissaryDiscount(7500));
        assertEquals(0.20, CrimsonBonuses.emissaryDiscount(19130));
    }

    @Test
    void keyCostIsRecipePlusDiscountedCoins() {
        // Fiery: 1.5M coins, 40 Enchanted Red Sand or Mycelium (the cheaper), 2 Nether Stars
        assertEquals(1_500_000 + 40 * 1000 + 2 * 50_000,
                CrimsonBonuses.keyCost(KuudraTier.FIERY, 0, null, 1000, 1500, 50_000), 0.001);
        assertEquals(1_500_000 * 0.8 + 40 * 1000 + 2 * 50_000,
                CrimsonBonuses.keyCost(KuudraTier.FIERY, 19130, null, 1000, 1500, 50_000), 0.001);
        assertEquals(200_000 + 2 * 100 + 2 * 50_000, CrimsonBonuses.keyCost(KuudraTier.BASIC, 0, null, 100, 100, 50_000), 0.001);
    }

    @Test
    void keyMaterialFollowsFaction() {
        // red sand 1000, mycelium 1500: Barbarian pays sand, Mage mycelium even when dearer, unknown the cheaper
        assertEquals(1_500_000 + 40 * 1000 + 100_000, CrimsonBonuses.keyCost(KuudraTier.FIERY, 0, "Barbarian", 1000, 1500, 50_000), 0.001);
        assertEquals(1_500_000 + 40 * 1500 + 100_000, CrimsonBonuses.keyCost(KuudraTier.FIERY, 0, "Mage", 1000, 1500, 50_000), 0.001);
        assertEquals(1_500_000 + 40 * 1000 + 100_000, CrimsonBonuses.keyCost(KuudraTier.FIERY, 0, null, 1000, 1500, 50_000), 0.001);
    }

    @Test
    void parsesLockedEchoOfEssenceCapture() {
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ECHO_OF_ESSENCE, 0, null),
                CrimsonBonuses.parseMenuItem("Echo of Essence", List.of("Hunting", "Your Essence Attributes are",
                        "0%➜+2% 0%➜+3% stronger.", "Buffed by Echo of Echoes attribute.", "Source: Komodo Dragon Shard (E22)",
                        "Rarity: EPIC", "Syphon 1 shard to unlock!", "Syphon 32 more to max!", "Left-Click to open!",
                        "Bazaar Buy Price: 1 Coins", "Bazaar Sell Price: 1 Coins", "No Craft Cost found")));
    }

    @Test
    void petBonus() {
        assertEquals(0.15, CrimsonBonuses.petBonus(PetRarity.RARE, 100), 1e-9);
        assertEquals(0.20, CrimsonBonuses.petBonus(PetRarity.LEGENDARY, 100), 1e-9);
        assertEquals(0, CrimsonBonuses.petBonus(PetRarity.COMMON, 100));
    }

    @Test
    void shardBonusMaximumIsThirteenPercent() {
        assertEquals(0.13, CrimsonBonuses.shardBonus(10, 10, 10), 1e-9);
        assertEquals(0.07, CrimsonBonuses.shardBonus(7, 0, 0), 1e-9);
        assertEquals(0, CrimsonBonuses.shardBonus(0, 10, 10));
    }

    @Test
    void parsesSyphonLines() {
        // from the user's logs (an Echo of Boxes line, not relevant to the bonus), and SkyHanni's syphon patterns
        assertNull(CrimsonBonuses.parseSyphon("+63 Echo of Boxes Attribute (Level 10) MAXED"));
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ECHO_OF_ESSENCE, 10, null),
                CrimsonBonuses.parseSyphon("+63 Echo of Essence Attribute (Level 10) MAXED"));
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ESSENCE_OF_CRIMSON, 4, null),
                CrimsonBonuses.parseSyphon("+12 Essence of Crimson Attribute (Level 4) - 8 more to upgrade!"));
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ECHO_OF_ECHOES, -1, false),
                CrimsonBonuses.parseToggle("Echo of Echoes is now disabled!"));
    }

    @Test
    void parsesMenuItems() {
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ESSENCE_OF_CRIMSON, 5, true),
                CrimsonBonuses.parseMenuItem("Essence of Crimson V", List.of("Enabled: Yes")));
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ECHO_OF_ESSENCE, 10, false),
                CrimsonBonuses.parseMenuItem("Komodo Dragon X", List.of("Enabled: No")));
        assertNull(CrimsonBonuses.parseMenuItem("Echo of Boxes I", List.of()));
        // a locked attribute: the user's capture of "Crop Speed" (not ours), and the same layout for Essence of Crimson
        assertNull(CrimsonBonuses.parseMenuItem("Crop Speed", List.of("Farming", "Grants 0➜+1 Crop Growth while in The Garden.",
                "Source: Locust Shard (C28)", "Rarity: COMMON", "Syphon 1 shard to unlock!", "Syphon 96 more to max!")));
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ESSENCE_OF_CRIMSON, 0, null),
                CrimsonBonuses.parseMenuItem("Essence of Crimson", List.of("Source: Lava Leech Shard (R26)", "Syphon 1 shard to unlock!")));
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ECHO_OF_ESSENCE, 0, null),
                CrimsonBonuses.parseMenuItem("Some Name", List.of("Source: Komodo Dragon Shard (E12)")));
        // real captures: other attributes are not ours
        assertNull(CrimsonBonuses.parseMenuItem("Mangrove Collector I", List.of("Foraging", "Source: Seagull Shard (U28)",
                "Rarity: UNCOMMON", "Enabled: Yes", "Attribute Level: 1", "Syphon 1 shard to level up!")));
        assertNull(CrimsonBonuses.parseMenuItem("Pest Fortune", List.of("Source: Cricket Shard (U19)", "Syphon 1 shard to unlock!")));
    }

    @Test
    void parsesUnlockedAndMaxedMenuItemsFromCaptures() {
        // the "Attribute Level:" line wins; extra lines from other mods are ignored
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ESSENCE_OF_CRIMSON, 4, true),
                CrimsonBonuses.parseMenuItem("Essence of Crimson IV", List.of("Mining", "Source: Lava Leech Shard (R26)",
                        "Rarity: RARE", "Enabled: Yes", "Attribute Level: 4", "Bazaar Buy Price: 1,000.0 Coins",
                        "Syphon 1 shard to level up!", "Right-Click to toggle!")));
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ECHO_OF_ESSENCE, 10, false),
                CrimsonBonuses.parseMenuItem("Echo of Essence X", List.of("Source: Komodo Dragon Shard (E12)",
                        "Enabled: No", "Attribute Level: 10 (MAX!)")));
        // no level line: the roman numeral of the name, attribute found via Source
        assertEquals(new CrimsonBonuses.AttributeLevel(CrimsonBonuses.ECHO_OF_ECHOES, 3, true),
                CrimsonBonuses.parseMenuItem("Odd Name III", List.of("Source: Tiamat Shard (X1)", "Enabled: Yes")));
    }
}
