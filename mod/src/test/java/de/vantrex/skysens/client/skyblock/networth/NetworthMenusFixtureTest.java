package de.vantrex.skysens.client.skyblock.networth;

import de.vantrex.skysens.client.skyblock.networth.NetworthMenus.MenuMatch;
import de.vantrex.skysens.client.skyblock.networth.NetworthMenus.MenuReading;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The readers against real menus ({@code /skysens networth dump} captures of 2026-12-08, see {@link MenuFixtures}). The
 * expected counts are what the same menus produced in a player's snapshot store.
 */
class NetworthMenusFixtureTest {

    private static MenuReading read(MenuFixtures fixture) {
        final MenuReading reading = fixture.read();
        assertNotNull(reading, fixture.title() + " was read as still loading");
        return reading;
    }

    private static List<String> ids(MenuReading reading) {
        return reading.items().stream().map(ItemSnapshot::itemId).toList();
    }

    @Test
    void enderChestPage() {
        final MenuFixtures fixture = MenuFixtures.load("ender-chest-1-4");
        assertEquals("ENDER_CHEST_1", fixture.match().key());
        final MenuReading reading = read(fixture);
        assertEquals(30, reading.items().size());
        assertTrue(reading.items().stream().allMatch(item -> item.slot() >= NetworthMenus.ROW));
        assertTrue(ids(reading).contains("SPOOKY_SHARD"), "content goes down to the last row");
    }

    @Test
    void backpack() {
        final MenuFixtures fixture = MenuFixtures.load("large-backpack-slot-1");
        assertEquals("BACKPACK_1", fixture.match().key());
        assertEquals(27, read(fixture).items().size());
    }

    @Test
    void armorWardrobe() {
        final MenuFixtures page1 = MenuFixtures.load("armor-sets-1-3");
        assertEquals("WARDROBE_1", page1.match().key());
        final MenuReading reading = read(page1);
        assertEquals(35, reading.items().size());
        assertTrue(reading.items().stream().allMatch(item -> item.slot() < 36), "the selector row holds no items");
        assertNull(NetworthMenus.read(page1.match(), page1.slotsBefore(36), page1.menuSize()), "no selector row yet");

        final MenuFixtures page3 = MenuFixtures.load("armor-sets-3-3");
        assertEquals("WARDROBE_3", page3.match().key());
        assertTrue(read(page3).items().isEmpty(), "locked page: glass panes only");
    }

    @Test
    void equipmentWardrobe() {
        final MenuFixtures page1 = MenuFixtures.load("equipment-sets-1-2");
        final MenuMatch match = page1.match();
        assertEquals(ContainerKind.EQUIPMENT_WARDROBE, match.kind());
        assertEquals("EQUIPMENT_WARDROBE_1", match.key());
        assertTrue(match.readable());
        final MenuReading reading = read(page1);
        assertEquals(23, reading.items().size());
        assertTrue(ids(reading).containsAll(List.of("DIVAN_PENDANT", "SAPPHIRE_CLOAK", "THE_PRIMORDIAL", "DWARVEN_HANDWARMERS")));
        assertTrue(reading.items().stream().allMatch(item -> item.uuid() != null), "uuid items: the worn set dedupes");
        assertNull(NetworthMenus.read(match, page1.slotsBefore(36), page1.menuSize()), "no selector row yet");

        final MenuFixtures page2 = MenuFixtures.load("equipment-sets-2-2");
        assertEquals("EQUIPMENT_WARDROBE_2", page2.match().key());
        assertTrue(read(page2).items().isEmpty(), "locked page");
        assertEquals("EQUIPMENT", ContainerKind.EQUIPMENT_WARDROBE.category());
    }

    @Test
    void sack() {
        final MenuFixtures fixture = MenuFixtures.load("enchanted-mining-sack");
        assertEquals("SACK_ENCHANTED_MINING", fixture.match().key());
        final MenuReading reading = read(fixture);
        assertEquals(29, reading.items().size(), "items with something stored");
        assertTrue(reading.items().stream().allMatch(item -> item.count() > 0));
    }

    @Test
    void gemstonesSack() {
        final MenuFixtures fixture = MenuFixtures.load("gemstones-sack");
        assertEquals("SACK_GEMSTONES", fixture.match().key());
        final MenuReading reading = read(fixture);
        assertEquals(32, reading.items().size(), "one entry per gem type and quality");
        assertTrue(ids(reading).stream().allMatch(id -> id.matches("(ROUGH|FLAWED|FINE)_[A-Z]+_GEM")), ids(reading).toString());
    }

    @Test
    void menusThatAreNotRead() {
        assertNull(MenuFixtures.load("storage").match(), "the storage overview only shows icons");
        assertFalse(MenuFixtures.load("sack-of-sacks").match().readable(), "no per-sack counts");
        assertNull(NetworthMenus.match("Co-op Auction House"));
        assertNull(NetworthMenus.match("Manage Auctions"));
        assertNull(NetworthMenus.match("Auctions Browser"));
        assertNull(NetworthMenus.match("Community Shop"));
    }

    @Test
    void accessoryBagPages() {
        final MenuFixtures page1 = MenuFixtures.load("accessory-bag-1-6");
        assertEquals("ACCESSORY_BAG_1", page1.match().key());
        final MenuReading reading = read(page1);
        assertEquals(23, reading.items().size(), "missing accessories (gray dye) and buttons are not items");
        assertTrue(ids(reading).contains("PERSONAL_COMPACTOR_MINING_4000"));
        assertEquals(6, NetworthMenus.pageCount(page1.match()));
        assertEquals("ACCESSORY_BAG_", NetworthMenus.pagePrefix(page1.match()));

        final MenuFixtures page6 = MenuFixtures.load("accessory-bag-6-6");
        assertEquals("ACCESSORY_BAG_6", page6.match().key());
        assertEquals(17, read(page6).items().size());
        assertNull(NetworthMenus.read(page6.match(), page6.slots().stream().filter(slot -> !slot.material().equals(
                "minecraft:player_head") || slot.skyblockId() == null).toList(), page6.menuSize()), "frame only: loading");
    }

    @Test
    void petPages() {
        final MenuFixtures page1 = MenuFixtures.load("pets-1-4");
        assertEquals("PETS_1", page1.match().key());
        final MenuReading reading = read(page1);
        assertEquals(28, reading.items().size());
        assertTrue(reading.items().stream().allMatch(item -> item.uuid() != null), "uuid or uniqueId: deduped across pages");
        assertEquals(4, NetworthMenus.pageCount(page1.match()));

        final MenuFixtures page4 = MenuFixtures.load("pets-4-4");
        assertEquals("PETS_4", page4.match().key());
        assertEquals(3, read(page4).items().size());
        assertEquals(1, NetworthMenus.pageCount(NetworthMenus.match("Pets")));
        assertEquals(0, NetworthMenus.pageCount(NetworthMenus.match("Ender Chest (1/9)")), "not a shrinking menu");
    }

    @Test
    void museumCategoryPages() {
        final MenuFixtures page8 = MenuFixtures.load("museum-combat-8-9");
        assertEquals("MUSEUM_COMBAT", page8.match().key());
        final MenuReading reading = read(page8);
        assertEquals(List.of("RUNAANS_BOW", "DELIRIUM_NECKLACE"), ids(reading), "armor set icons stay a TODO");
        assertEquals(21, reading.notInMuseum().size(), "retrieved items (lime dye)");

        final MenuFixtures page9 = MenuFixtures.load("museum-combat-9-9");
        assertEquals("MUSEUM_COMBAT", page9.match().key());
        final List<ItemSnapshot> merged = NetworthMenus.mergeMuseum(reading.items(), read(page9));
        assertEquals(2, merged.size(), "page 9 has only armor sets and retrieved items; page 8's items stay");
    }

    @Test
    void bankMenusShowExactBalances() {
        final MenuFixtures overview = MenuFixtures.load("bank");
        assertNull(overview.match());
        assertEquals(java.util.Map.of(ContainerKind.BANK_COOP, 1_000_000_000.0, ContainerKind.BANK_PERSONAL, 2.5),
                NetworthMenus.bankBalances(overview.title(), overview.slots()));
        final MenuFixtures coop = MenuFixtures.load("bank-coop-account");
        assertEquals(java.util.Map.of(ContainerKind.BANK_COOP, 1_000_000_000.0),
                NetworthMenus.bankBalances(coop.title(), coop.slots()));
        final MenuFixtures personal = MenuFixtures.load("bank-personal-account");
        assertEquals(java.util.Map.of(ContainerKind.BANK_PERSONAL, 2.5),
                NetworthMenus.bankBalances(personal.title(), personal.slots()));
        assertTrue(NetworthMenus.bankBalances("Quiver", coop.slots()).isEmpty());
    }

    @Test
    void essenceFromTheGuideAndShops() {
        final MenuFixtures guide = MenuFixtures.load("essence-guide");
        final java.util.Map<String, Long> essence = NetworthMenus.essenceBalances(guide.title(), guide.slots());
        assertEquals(11, essence.size());
        assertEquals(15_557L, essence.get("UNDEAD"));
        assertEquals(0L, essence.get("WITHER"));
        final MenuFixtures shop = MenuFixtures.load("undead-essence-shop");
        assertEquals(java.util.Map.of("UNDEAD", 15_557L), NetworthMenus.essenceBalances(shop.title(), shop.slots()),
                "a mod's summary line (Essence Owned: 15.557) is not read");
    }

    @Test
    void bagsAndQuiver() {
        final MenuFixtures quiver = MenuFixtures.load("quiver");
        assertEquals("QUIVER", quiver.match().key());
        final MenuReading arrows = read(quiver);
        assertEquals(42, arrows.items().size());
        assertEquals(40 + 64 * 39, arrows.items().stream().filter(item -> item.itemId().equals("ARROW"))
                .mapToLong(ItemSnapshot::count).sum());

        final MenuFixtures potions = MenuFixtures.load("potion-bag");
        assertEquals("POTION_BAG_1", potions.match().key());
        assertTrue(potions.match().readable());
        assertTrue(read(potions).items().isEmpty(), "an empty bag is stored as empty");

        final MenuFixtures bait = MenuFixtures.load("bait-sack");
        assertEquals("SACK_BAIT", bait.match().key());
        assertEquals(9, read(bait).items().size());

        assertFalse(MenuFixtures.load("runes-sack").match().readable(), "runes have no SkyBlock id in the sack");
    }
}
