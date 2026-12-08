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
}
