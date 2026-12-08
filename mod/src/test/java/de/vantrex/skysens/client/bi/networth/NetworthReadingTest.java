package de.vantrex.skysens.client.bi.networth;

import de.vantrex.skysens.client.skyblock.networth.ContainerKind;
import de.vantrex.skysens.client.skyblock.networth.ContainerSnapshot;
import de.vantrex.skysens.client.skyblock.networth.ItemSnapshot;
import de.vantrex.skysens.client.skyblock.networth.ScalarReading;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.networth.calculator.ProfileNetworthCalculator;
import de.vantrex.skysens.shared.networth.catalog.ItemCatalog;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link NetworthInputs#prepare} and {@link NetworthReading#of} over real engine runs. */
class NetworthReadingTest {

    private static final UUID ACCOUNT = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    private static ItemSnapshot stack(int slot, String id, long count) {
        return new ItemSnapshot(slot, id, id, count, "{id:\"" + id + "\"}", null, false, false, "RARE");
    }

    @Test
    void joinsTheFourRunsAndSumsIdenticalStacks() {
        final ContainerSnapshot inventory = new ContainerSnapshot("INVENTORY", ContainerKind.INVENTORY, "",
                List.of(stack(0, "ENCHANTED_DIAMOND", 64), stack(1, "ENCHANTED_DIAMOND", 64),
                        new ItemSnapshot(2, "HYPERION", "Hyperion", 1,
                                "{id:\"HYPERION\",uuid:\"11111111-2222-3333-4444-555555555555\"}",
                                "11111111-2222-3333-4444-555555555555", false, false, "LEGENDARY SWORD")),
                1_000, "INVENTORY");
        final ContainerSnapshot sack = new ContainerSnapshot("SACK_MINING", ContainerKind.SACK, "Mining Sack",
                List.of(new ItemSnapshot(-1, "COAL", "Coal", 1_000, "{id:\"COAL\"}", null, false, false, "")),
                500, "MENU");
        final NetworthInputs.Prepared prepared = NetworthInputs.prepare(ACCOUNT, List.of(inventory, sack),
                List.of(new ScalarReading(ContainerKind.PURSE, 2_500_000, 900, "MENU")));

        final PriceBook bo = PriceBook.of(Map.of("ENCHANTED_DIAMOND", 1_000, "HYPERION", 500_000_000, "COAL", 2));
        final PriceBook ib = PriceBook.of(Map.of("ENCHANTED_DIAMOND", 1_200, "HYPERION", 500_000_000, "COAL", 3));
        final ProfileNetworthCalculator calculator = new ProfileNetworthCalculator(ItemCatalog.EMPTY);
        final NetworthReading reading = NetworthReading.of(prepared,
                calculator.calculate(prepared.input(), bo, false), calculator.calculate(prepared.input(), ib, false),
                calculator.calculate(prepared.input(), bo, true), calculator.calculate(prepared.input(), ib, true));

        assertEquals(3, reading.items().size(), reading.items().keySet().toString());
        final NetworthReading.ItemState diamonds = reading.items().values().stream()
                .filter(i -> i.key().equals("ENCHANTED_DIAMOND")).findFirst().orElseThrow();
        assertEquals(128, diamonds.count());
        assertEquals(128_000, diamonds.bo(), 0.001);
        assertEquals(153_600, diamonds.ib(), 0.001);
        assertTrue(diamonds.uid().startsWith("s:"));
        final NetworthReading.ItemState hyperion = reading.items().values().stream()
                .filter(i -> i.key().equals("HYPERION")).findFirst().orElseThrow();
        assertEquals(NetworthIdentity.ofUuid(ACCOUNT, "11111111-2222-3333-4444-555555555555"), hyperion.uid());
        final NetworthReading.ItemState coal = reading.items().values().stream()
                .filter(i -> i.key().equals("COAL")).findFirst().orElseThrow();
        assertEquals("SACK_MINING", coal.container());
        assertEquals(2_000, coal.bo(), 0.001);

        final NetworthReading.CategoryState inv = reading.categories().get(NetworthCategories.INVENTORY);
        assertEquals(128_000 + 500_000_000, inv.valueBo(), 0.001);
        assertEquals(153_600 + 500_000_000, inv.valueIb(), 0.001);
        assertEquals(inv.valueBo(), inv.ncBo(), 0.001);
        assertEquals(1_000, inv.lastSeen());
        assertEquals(2_500_000, reading.categories().get(NetworthCategories.PURSE).valueBo(), 0.001);
        assertEquals(900, reading.categories().get(NetworthCategories.PURSE).lastSeen());
        assertEquals(500, reading.categories().get(NetworthCategories.SACKS).lastSeen());

        final NetworthReading.ContainerState container = reading.containers().stream()
                .filter(c -> c.key().equals("INVENTORY")).findFirst().orElseThrow();
        assertEquals(3, container.items());
        assertEquals(128_000 + 500_000_000, container.bo(), 0.001);
        assertEquals(500_000_000 + 128_000 + 2_000 + 2_500_000, reading.totalBo(), 0.001);
    }
}
