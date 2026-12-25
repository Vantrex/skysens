package de.vantrex.skysens.client.skyblock.compactor;

import de.vantrex.skysens.client.skyblock.compactor.CompactorMenu.Item;
import de.vantrex.skysens.client.skyblock.compactor.CompactorMenu.Reading;
import de.vantrex.skysens.client.skyblock.compactor.CompactorMenu.Slot;
import de.vantrex.skysens.client.skyblock.compactor.CompactorMenu.State;
import de.vantrex.skysens.client.skyblock.recipe.CompactionRecipes;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The strings are the user's captures of {@code /compactor combat} (2026-12-04), lore wrapped as in the tooltip.
 * The enabled item variant was not captured; it follows the disabled one ("Click to disable!" / "ENABLED").
 */
class CompactorMenuTest {

    /** Captured: Whipped Magma Cream, disabled, followed by other mods' price lines. */
    private static final Slot WHIPPED_MAGMA_CREAM = new Slot("Whipped Magma Cream", List.of(
            "Automatically compacts 160x",
            "Enchanted Magma Cream from your",
            "sacks into 1x Whipped Magma Cream.",
            "",
            "Click to enable!",
            "",
            "DISABLED",
            "NPC Sell Price:     204,800.0 Coins",
            "Bazaar Buy Price: 204,956.2 Coins",
            "Bazaar Sell Price: 192,654.6 Coins",
            "Buy: 204.96K Sell: 192.65K",
            "Vol: 12.49K/5.62K",
            "Full Craft Cost: 108.6K"));
    private static final Slot ENCHANTED_ANCIENT_CLAW = new Slot("Enchanted Ancient Claw", List.of(
            "Automatically compacts 160x Ancient",
            "Claw from your sacks into 1x",
            "Enchanted Ancient Claw.",
            "",
            "Click to disable!",
            "",
            "ENABLED"));
    private static final Slot AUTO_COMPACTING_MIXED = new Slot("Toggle Auto Compacting", List.of(
            "Click to toggle auto compacting for",
            "all Combat items.",
            "",
            "Currently: MIXED",
            "",
            "Click to disable all!"));
    private static final Slot AUTO_COMPACTING_DISABLED = new Slot("Toggle Auto Compacting", List.of(
            "Click to toggle auto compacting for",
            "all Combat items.",
            "",
            "Currently: DISABLED",
            "",
            "Click to enable all!"));
    private static final Slot THRESHOLD_ENABLED = new Slot("Toggle 25% Threshold", List.of(
            "When enabled, will leave 25% of your",
            "Sack's capacity uncompacted.",
            "",
            "Currently: ENABLED",
            "",
            "Click to disable!"));
    private static final Slot THRESHOLD_DISABLED = new Slot("Toggle 25% Threshold", List.of(
            "When enabled, will leave 25% of your",
            "Sack's capacity uncompacted.",
            "",
            "Currently: DISABLED",
            "",
            "Click to enable!"));

    @Test
    void titles() {
        assertEquals("Combat", CompactorMenu.compactor("Personal Combat Compactor"));
        assertEquals("Husbandry", CompactorMenu.compactor("Personal Husbandry Compactor"));
        assertEquals("Mining", CompactorMenu.compactor("(1/2) Personal Mining Compactor"));
        assertEquals("Mining", CompactorMenu.compactor("Personal Mining Compactor (2/2)"));
        assertEquals(CompactorMenu.UNNAMED, CompactorMenu.compactor("Personal Compactor"));
        assertNull(CompactorMenu.compactor("Combat Sack"));
        assertNull(CompactorMenu.compactor("Personal Compactor 7000"));
        assertNull(CompactorMenu.read("SkyBlock Menu", List.of(WHIPPED_MAGMA_CREAM)));
    }

    @Test
    void capturedMenu() {
        final Reading reading = CompactorMenu.read("Personal Combat Compactor",
                List.of(WHIPPED_MAGMA_CREAM, ENCHANTED_ANCIENT_CLAW, new Slot("Close", List.of()), AUTO_COMPACTING_MIXED, THRESHOLD_ENABLED));
        assertEquals(new Reading("Combat", List.of(
                new Item("Whipped Magma Cream", "Enchanted Magma Cream", 160, State.DISABLED),
                new Item("Enchanted Ancient Claw", "Ancient Claw", 160, State.ENABLED)), State.MIXED, State.ENABLED), reading);
    }

    @Test
    void buttonsDisabled() {
        final Reading reading = CompactorMenu.read("Personal Combat Compactor", List.of(AUTO_COMPACTING_DISABLED, THRESHOLD_DISABLED));
        assertEquals(new Reading("Combat", List.of(), State.DISABLED, State.DISABLED), reading);
    }

    @Test
    void buttonsAreNoItems() {
        // they say "Click to enable!" / "Currently: ENABLED" too, but have no "Automatically compacts" sentence
        assertNull(CompactorMenu.item(THRESHOLD_ENABLED.lore()));
        assertNull(CompactorMenu.item(AUTO_COMPACTING_MIXED.lore()));
    }

    @Test
    void stateFromEitherLine() {
        assertEquals(State.DISABLED, CompactorMenu.itemState(List.of("Click to enable!")));
        assertEquals(State.DISABLED, CompactorMenu.itemState(List.of("DISABLED")));
        assertEquals(State.ENABLED, CompactorMenu.itemState(List.of("Click to disable!")));
        assertEquals(State.ENABLED, CompactorMenu.itemState(List.of("ENABLED")));
        assertEquals(State.UNKNOWN, CompactorMenu.itemState(List.of("Click to enable!", "ENABLED")));
        assertEquals(State.UNKNOWN, CompactorMenu.itemState(List.of("Currently: ENABLED")));
        assertEquals(State.UNKNOWN, CompactorMenu.itemState(List.of()));
    }

    @Test
    void recipeWithoutStateAndBigNumbers() {
        final Item item = CompactorMenu.item(List.of("Automatically compacts 1,280x Hard Stone from your sacks into 1x",
                "Concentrated Stone.", "Requires Mining XI."));
        assertEquals(new Item("Concentrated Stone", "Hard Stone", 1280, State.UNKNOWN), item);
        assertEquals(new Item("Enchanted Snow Block", "Snowball", 4, State.ENABLED), CompactorMenu.item(List.of(
                "Automatically compacts 640x Snowball from your sacks into 160x Enchanted Snow Block.", "ENABLED")));
        assertNull(CompactorMenu.item(List.of("Automatically compacts 5x Snowball from your sacks into 2x Snow Block.")));
    }

    @Test
    void unknownStateKeepsWhatWasReadBefore() {
        // never read before: stays null ("the lore said neither")
        assertNull(CompactorMenu.enabled(State.UNKNOWN, null));
        assertEquals(Boolean.TRUE, CompactorMenu.enabled(State.UNKNOWN, true));
        assertEquals(Boolean.FALSE, CompactorMenu.enabled(State.UNKNOWN, false));
        assertEquals(Boolean.TRUE, CompactorMenu.enabled(State.ENABLED, null));
        assertEquals(Boolean.FALSE, CompactorMenu.enabled(State.DISABLED, true));
    }

    @Test
    void settingsFromTheRepository() {
        final CompactorRepository.ProfileData mine = new CompactorRepository.ProfileData();
        final CompactorRepository.CompactorData combat = new CompactorRepository.CompactorData();
        combat.items.put("Whipped Magma Cream", itemData("Enchanted Magma Cream", 160, false));
        combat.items.put("Enchanted Ancient Claw", itemData("Ancient Claw", 160, true));
        combat.items.put("Enchanted Bone", itemData("Bone", 160, null));
        mine.compactors.put("Combat", combat);
        final CompactorRepository.ProfileData other = new CompactorRepository.ProfileData();
        final CompactorRepository.CompactorData mining = new CompactorRepository.CompactorData();
        mining.items.put("Enchanted Hard Stone", itemData("Hard Stone", 576, false));
        other.compactors.put("Mining", mining);

        final CompactorSettings settings = CompactorSettings.of(mine, List.of(mine, other));
        assertEquals(State.DISABLED, settings.state("Whipped Magma Cream"));
        assertEquals(State.ENABLED, settings.state("enchanted ancient claw"));
        assertEquals(State.UNKNOWN, settings.state("Enchanted Bone"));
        // other profile: its states don't count, its recipes do
        assertEquals(State.UNKNOWN, settings.state("Enchanted Hard Stone"));
        assertEquals(4, settings.recipes().size());

        final CompactionRecipes neu = CompactionRecipes.of(List.of(new CompactionRecipes.Recipe("Enchanted Hard Stone", "Hard Stone", 500),
                new CompactionRecipes.Recipe("Enchanted Diamond", "Diamond", 160)));
        final CompactionRecipes merged = settings.applyTo(neu);
        assertEquals(576, merged.amount("Enchanted Hard Stone", "Hard Stone"));
        assertEquals(160, merged.amount("Enchanted Diamond", "Diamond"));
        assertEquals(160, merged.amount("Enchanted Bone", "Bone"));
        assertEquals(State.UNKNOWN, CompactorSettings.of(null, List.of()).state("Whipped Magma Cream"));
        assertEquals(State.DISABLED, CompactorSettings.fromStates(Map.of("Whipped Magma Cream", State.DISABLED), List.of())
                .state("Whipped Magma Cream"));
    }

    private static CompactorRepository.ItemData itemData(String input, int amount, Boolean enabled) {
        final CompactorRepository.ItemData data = new CompactorRepository.ItemData();
        data.input = input;
        data.amount = amount;
        data.enabled = enabled;
        return data;
    }
}
