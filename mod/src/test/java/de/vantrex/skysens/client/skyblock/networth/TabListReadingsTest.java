package de.vantrex.skysens.client.skyblock.networth;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Bank line and essence container from tab list readings. */
class TabListReadingsTest {

    @Test
    void coopBankLineFromADump() {
        // lines as in a tab list dump of 2026-12-08 (Profile widget), formatting stripped
        final BankTabLine.Balances bank = BankTabLine.parse(List.of("Gems: 30.8k", "Bank: 1B / 2",
                "Interest: 6 Hours (Bank is full!)"));
        assertEquals(1e9, bank.profile());
        assertEquals(2.0, bank.personal());
    }

    @Test
    void soloBankLineAndRounding() {
        final BankTabLine.Balances bank = BankTabLine.parse(List.of(" Bank: 250.5M "));
        assertEquals(250.5e6, bank.profile());
        assertNull(bank.personal());
        assertEquals(12_300, BankTabLine.amount("12.3k"));
        assertEquals(0.5e9, BankTabLine.rounding("1B"), "a menu reading within this stays");
        assertEquals(0.05e6, BankTabLine.rounding("250.5M"), 1e-6);
        assertEquals(0, BankTabLine.rounding("1,234,567"));
        assertEquals(1_234_567, BankTabLine.amount("1,234,567"));
        assertNull(BankTabLine.parse(List.of("Bank: ?", "Purse: 5")));
        assertEquals(1_234_567_890.0, BankTabLine.parse(List.of("Bank: 1,234,567,890")).profile(), "full numbers are exact");
        final BankTabLine.Balances unknownCoop = BankTabLine.parse(List.of("Bank: ... / 3.5M"));
        assertNull(unknownCoop.profile());
        assertEquals(3.5e6, unknownCoop.personal());
    }

    @Test
    void essenceMergeKeepsTypesNotShown() {
        final List<ItemSnapshot> first = NetworthEssence.merge(List.of(), Map.of("WITHER", 1200L, "DRAGON", 50L));
        assertEquals(2, first.size());
        final List<ItemSnapshot> second = NetworthEssence.merge(first, Map.of("WITHER", 1300L, "DRAGON", 0L,
                "CRIMSON", 7L));
        assertEquals(2, second.size());
        final ItemSnapshot wither = second.stream().filter(i -> i.itemId().equals("ESSENCE_WITHER")).findFirst().orElseThrow();
        assertEquals(1300, wither.count());
        assertEquals("Wither Essence", wither.name());
        assertEquals("Crimson Essence", second.get(1).name());
    }
}
