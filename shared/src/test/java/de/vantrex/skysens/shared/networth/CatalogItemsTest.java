package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthGemstoneSlot;
import de.vantrex.skysens.shared.bi.api.NetworthItemCost;
import de.vantrex.skysens.shared.bi.api.NetworthPrestige;
import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.catalog.CatalogItems;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.catalog.ItemCost;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogItemsTest {

    @Test
    void convertsTheFeedItem() {
        NetworthCatalogItem dto = new NetworthCatalogItem("SWORD", 100.0, null, null, "Sword", "LEGENDARY",
                List.of(new NetworthGemstoneSlot("COMBAT", List.of(new NetworthItemCost("COINS", null, null, null, 250000.0))),
                        new NetworthGemstoneSlot("JADE", null)),
                List.of(List.of(new NetworthItemCost("ESSENCE", "WITHER", null, 150, null))),
                new NetworthPrestige("NEXT_SWORD", List.of(new NetworthItemCost("ITEM", null, "KUUDRA_TEETH", 80, null))));

        ItemCatalog catalog = CatalogItems.fromFeed(Map.of("SWORD", dto));
        CatalogItem item = catalog.find("SWORD").orElseThrow();

        assertEquals("Sword", item.name());
        assertEquals("LEGENDARY", item.tier());
        assertEquals(100.0, item.npcSellPrice());
        assertEquals(false, item.soulbound());
        assertEquals(new ItemCost("COINS", null, null, 0, 250000), item.gemstoneSlots().get(0).costs().get(0));
        assertNull(item.gemstoneSlots().get(1).costs());
        assertEquals(new ItemCost("ESSENCE", "WITHER", null, 150, 0), item.upgradeCosts().get(0).get(0));
        assertEquals("NEXT_SWORD", item.prestigeItem());
        assertEquals(new ItemCost("ITEM", null, "KUUDRA_TEETH", 80, 0), item.prestigeCosts().get(0));
        assertTrue(catalog.find("OTHER").isEmpty());
        assertTrue(catalog.find(null).isEmpty());
    }

    @Test
    void absentFieldsStayNull() {
        CatalogItem item = CatalogItems.fromDto("X",
                new NetworthCatalogItem("COSMETIC", null, true, "SOLO", null, null, null, null, null));
        assertEquals("COSMETIC", item.category());
        assertTrue(item.soulbound());
        assertNull(item.upgradeCosts());
        assertNull(item.gemstoneSlots());
        assertNull(item.prestigeItem());
        assertNull(item.prestigeCosts());
    }
}
