package de.vantrex.skysens.client.skyblock.networth;

import de.vantrex.skysens.client.skyblock.networth.NetworthMenus.MenuMatch;
import de.vantrex.skysens.client.skyblock.networth.NetworthMenus.MenuReading;
import de.vantrex.skysens.client.skyblock.networth.NetworthMenus.MenuSlot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Titles and layouts are from other mods' sources (SkyBlockAPI, SkyHanni, Skysoft), not yet from in-game captures:
 * the slots below are synthetic. Replace them with fixtures from {@code /skysens networth dump} files once available.
 */
class NetworthMenusTest {

    private static MenuSlot item(int index, String id, String name, String... lore) {
        return new MenuSlot(index, "minecraft:diamond_sword", 1, name, List.of(lore), id, false, "{id:\"" + id + "\"}", null);
    }

    private static MenuSlot glass(int index) {
        return new MenuSlot(index, "minecraft:black_stained_glass_pane", 1, " ", List.of(), null, false, "", null);
    }

    private static MenuSlot button(int index, String material, String name) {
        return new MenuSlot(index, material, 1, name, List.of(), null, false, "", null);
    }

    @Test
    void matchesTitles() {
        assertEquals("ENDER_CHEST_2", NetworthMenus.match("Ender Chest (2/9)").key());
        assertEquals("BACKPACK_14", NetworthMenus.match("Jumbo Backpack (Slot #14)").key());
        assertEquals("BACKPACK_3", NetworthMenus.match("Greater Backpack ✦ (Slot #3)").key());
        assertEquals("WARDROBE_2", NetworthMenus.match("(2/3) Armor Sets").key());
        assertEquals("PETS_1", NetworthMenus.match("Pets").key());
        assertEquals("PETS_2", NetworthMenus.match("(2/3) Pets").key());
        assertEquals("PETS_3", NetworthMenus.match("Pets (3/3)").key());
        assertEquals("ACCESSORY_BAG_1", NetworthMenus.match("Accessory Bag").key());
        assertEquals("ACCESSORY_BAG_4", NetworthMenus.match("(4/6) Accessory Bag").key());
        assertEquals("ACCESSORY_BAG_5", NetworthMenus.match("Accessory Bag (5/6)").key());
        assertEquals("SACK_LARGE_MINING", NetworthMenus.match("Large Mining Sack").key());
        assertEquals("MUSEUM_WEAPONS", NetworthMenus.match("Museum ➜ Weapons").key());
        assertEquals("MUSEUM_COMBAT", NetworthMenus.match("(2/9) Museum ➜ Combat").key(), "pages merge into one");
        assertEquals("FISHING_BAG_1", NetworthMenus.match("Fishing Bag").key());
        assertEquals("POTION_BAG_2", NetworthMenus.match("(2/2) Potion Bag").key());
        assertEquals(ContainerKind.EQUIPMENT, NetworthMenus.match("Your Equipment and Stats").kind());
        assertEquals(ContainerKind.EQUIPMENT, NetworthMenus.match("Stats & Equipment").kind());
        assertEquals(ContainerKind.PERSONAL_VAULT, NetworthMenus.match("Personal Vault").kind());
        assertEquals(ContainerKind.QUIVER, NetworthMenus.match("Quiver").kind());
        assertNull(NetworthMenus.match("Storage"));
        assertNull(NetworthMenus.match("Your Museum"));
        assertNull(NetworthMenus.match("Rift Storage (1/2)"));
        assertNull(NetworthMenus.match("Wardrobe (1/3)"));
    }

    @Test
    void filteredAndUnknownMenusAreNotRead() {
        assertFalse(NetworthMenus.match("Pets: \"ender\"").readable());
        assertFalse(NetworthMenus.match("(1/2) Pets: \"e\"").readable());
        assertFalse(NetworthMenus.match("Pets: \"e\" (1/2)").readable());
        final MenuMatch sackOfSacks = NetworthMenus.match("Sack of Sacks");
        assertEquals(ContainerKind.SACK_UNKNOWN, sackOfSacks.kind());
        assertFalse(sackOfSacks.readable());
        assertFalse(NetworthMenus.match("Runes Sack").readable());
        assertNull(NetworthMenus.match("Bank"), "banker menus only show coin amounts");
        assertTrue(NetworthMenus.isBankMenu("Co-op Bank Account"));
    }

    @Test
    void enderChestSkipsTheNavigationRowAndWaitsForIt() {
        final MenuMatch match = NetworthMenus.match("Ender Chest (1/9)");
        final List<MenuSlot> loading = List.of(item(9, "HYPERION", "Hyperion"));
        assertNull(NetworthMenus.read(match, loading, 54), "no top row yet: still loading");

        final List<MenuSlot> slots = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            slots.add(i == 4 ? button(i, "minecraft:arrow", "Next Page") : glass(i));
        }
        final MenuReading empty = NetworthMenus.read(match, slots, 54);
        assertNotNull(empty);
        assertTrue(empty.items().isEmpty(), "an emptied page is read as empty, not skipped");

        slots.add(item(9, "HYPERION", "Hyperion"));
        slots.add(button(10, "minecraft:stone", "Unknown")); // no SkyBlock id
        final MenuReading reading = NetworthMenus.read(match, slots, 54);
        assertEquals(1, reading.items().size());
        assertEquals("HYPERION", reading.items().getFirst().itemId());
        assertEquals(9, reading.items().getFirst().slot());
    }

    @Test
    void wardrobeReadsArmorColumnsOnceTheSelectorRowIsThere() {
        final MenuMatch match = NetworthMenus.match("(1/3) Armor Sets");
        final List<MenuSlot> slots = new ArrayList<>(List.of(item(0, "NECRON_HELMET", "Necron's Helmet"),
                item(9, "NECRON_CHESTPLATE", "Necron's Chestplate"), glass(1)));
        assertNull(NetworthMenus.read(match, slots, 54));
        slots.add(button(36, "minecraft:lime_dye", "Slot 1: Equipped"));
        slots.add(button(37, "minecraft:red_dye", "Slot 2: Locked"));
        final MenuReading reading = NetworthMenus.read(match, slots, 54);
        assertEquals(List.of("NECRON_HELMET", "NECRON_CHESTPLATE"),
                reading.items().stream().map(ItemSnapshot::itemId).toList());
    }

    @Test
    void petsOnlyFromThePetArea() {
        final MenuMatch match = NetworthMenus.match("(1/2) Pets");
        final MenuSlot pet = new MenuSlot(10, "minecraft:player_head", 1, "[Lvl 100] Ender Dragon", List.of(), "PET",
                true, "{petInfo:\"{}\"}", "pet-uuid");
        final MenuSlot sidePet = new MenuSlot(18, "minecraft:player_head", 1, "[Lvl 1] Bee", List.of(), "PET",
                true, "", null);
        final MenuSlot bottomButton = item(49, "SOMETHING", "Close");
        final MenuReading reading = NetworthMenus.read(match, List.of(pet, sidePet, bottomButton), 54);
        assertEquals(1, reading.items().size());
        assertEquals("pet-uuid", reading.items().getFirst().uuid());
    }

    @Test
    void petUuidFallsBackToUniqueId() {
        // petInfo shapes as the pets menu sends them (values made up)
        final String withUuid = "{\"type\":\"ARMADILLO\",\"tier\":\"COMMON\",\"uuid\":\"uuid-a\",\"uniqueId\":\"unique-a\"}";
        final String oldPet = "{\"type\":\"KUUDRA\",\"tier\":\"RARE\",\"uniqueId\":\"unique-b\",\"extraData\":{}}";
        assertEquals("uuid-a", NetworthMenus.petUuid(withUuid), "an existing uuid keeps its identity");
        assertEquals("unique-b", NetworthMenus.petUuid(oldPet));
        assertNull(NetworthMenus.petUuid("{\"type\":\"BEE\"}"));
        assertNull(NetworthMenus.petUuid("not json"));
        assertNull(NetworthMenus.petUuid(null));
    }

    @Test
    void petAndAccessoryPagesWithoutItemsAreStillLoading() {
        // the frame arrives before the items: storing it would wipe the stored page (T084)
        final List<MenuSlot> frame = List.of(glass(0), glass(8), button(49, "minecraft:barrier", "Close"),
                button(53, "minecraft:arrow", "Next Page"));
        assertNull(NetworthMenus.read(NetworthMenus.match("(1/4) Pets"), frame, 54));
        assertNull(NetworthMenus.read(NetworthMenus.match("(1/6) Accessory Bag"), frame, 54));
    }

    @Test
    void equipmentSlots() {
        final MenuMatch match = NetworthMenus.match("Your Equipment and Stats");
        final MenuReading reading = NetworthMenus.read(match, List.of(item(10, "NECKLACE_A", "A"),
                button(19, "minecraft:light_gray_stained_glass_pane", "Empty Cloak Slot"), item(28, "BELT_B", "B"),
                item(37, "GLOVES_C", "C"), item(11, "OTHER", "Other")), 54);
        assertEquals(List.of("NECKLACE_A", "BELT_B", "GLOVES_C"), reading.items().stream().map(ItemSnapshot::itemId).toList());
    }

    @Test
    void sackAmountsFromLore() {
        final MenuMatch match = NetworthMenus.match("Mining Sack");
        final MenuReading reading = NetworthMenus.read(match, List.of(
                item(10, "MITHRIL_ORE", "Mithril", "Item Description", "", "Stored: 28,183/60.5k", "", "Click to pickup!"),
                item(11, "TITANIUM_ORE", "Titanium", "Stored: 0/60.5k"),
                item(12, "STARFALL", "Starfall")), 54);
        assertEquals(1, reading.items().size());
        assertEquals(28_183, reading.items().getFirst().count());
        assertEquals("Mithril", reading.items().getFirst().name());
    }

    @Test
    void gemstoneSackSplitsQualities() {
        final MenuMatch match = NetworthMenus.match("Gemstones Sack");
        final MenuReading reading = NetworthMenus.read(match, List.of(item(10, "ROUGH_RUBY_GEM", "Ruby Gemstones",
                "Rough: 1,234 (1,234)", "Flawed: 0 (0)", "Fine: 12 (960,000)")), 54);
        assertEquals(List.of("ROUGH_RUBY_GEM", "FINE_RUBY_GEM"), reading.items().stream().map(ItemSnapshot::itemId).toList());
        assertEquals(1_234, reading.items().get(0).count());
        assertEquals(12, reading.items().get(1).count());
    }

    @Test
    void museumKeepsDonatedAndDropsRetrieved() {
        final MenuMatch match = NetworthMenus.match("Museum ➜ Weapons");
        final MenuReading first = NetworthMenus.read(match, List.of(
                item(10, "HYPERION", "Heroic Hyperion ✪✪✪✪✪"),
                button(11, "minecraft:gray_dye", "Midas' Sword"),
                item(12, "SOME_SET", "Some Armor", "Right-click to view armor set!"),
                button(13, "minecraft:light_gray_stained_glass_pane", " ")), 54);
        assertEquals(List.of("HYPERION"), first.items().stream().map(ItemSnapshot::itemId).toList());
        assertTrue(first.notInMuseum().isEmpty(), "not donated (gray) can't remove anything");

        // another page of the same category: both stay
        final MenuReading second = NetworthMenus.read(match, List.of(item(10, "GIANTS_SWORD", "Giant's Sword")), 54);
        List<ItemSnapshot> merged = NetworthMenus.mergeMuseum(NetworthMenus.mergeMuseum(List.of(), first), second);
        assertEquals(List.of("HYPERION", "GIANTS_SWORD"), merged.stream().map(ItemSnapshot::itemId).toList());

        // the Hyperion was retrieved: lime dye with its plain name
        final MenuReading retrieved = NetworthMenus.read(match, List.of(button(10, "minecraft:lime_dye", "Hyperion")), 54);
        merged = NetworthMenus.mergeMuseum(merged, retrieved);
        assertEquals(List.of("GIANTS_SWORD"), merged.stream().map(ItemSnapshot::itemId).toList());
    }

    @Test
    void notDonatedNeverRemovesADonatedItem() {
        final MenuMatch match = NetworthMenus.match("Museum ➜ Weapons");
        final List<ItemSnapshot> stored = NetworthMenus.read(match,
                List.of(item(10, "STARRED_SHADOW_FURY", "Starred Shadow Fury")), 54).items();
        final MenuReading page = NetworthMenus.read(match, List.of(button(11, "minecraft:gray_dye", "Shadow Fury")), 54);
        assertEquals(List.of("STARRED_SHADOW_FURY"),
                NetworthMenus.mergeMuseum(stored, page).stream().map(ItemSnapshot::itemId).toList());
    }

    @Test
    void soulboundFlagsAndLastLoreLine() {
        final MenuMatch match = NetworthMenus.match("Personal Vault");
        final MenuReading reading = NetworthMenus.read(match, List.of(
                item(0, "A", "A", "Damage: +1", "* Co-op Soulbound *", "LEGENDARY SWORD", ""),
                item(1, "B", "B", "* Soulbound *", "EPIC COSMETIC"),
                item(2, "SKYBLOCK_MENU", "SkyBlock Menu")), 54);
        assertEquals(2, reading.items().size());
        final ItemSnapshot a = reading.items().get(0);
        assertTrue(a.soulbound() && a.coopSoulbound());
        assertEquals("LEGENDARY SWORD", a.lastLoreLine());
        final ItemSnapshot b = reading.items().get(1);
        assertTrue(b.soulbound() && !b.coopSoulbound());
        assertEquals("EPIC COSMETIC", b.lastLoreLine());
    }
}
