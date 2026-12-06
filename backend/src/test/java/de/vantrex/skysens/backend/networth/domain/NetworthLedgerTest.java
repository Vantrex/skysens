package de.vantrex.skysens.backend.networth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.backend.networth.domain.NetworthLedger.CategoryTotal;
import de.vantrex.skysens.shared.bi.api.NetworthValues;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NetworthLedgerTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private static Reading r(UUID owner, String type, String key, long minutes, double bo, Double ib) {
        return r(owner, type, key, minutes, bo, ib, null);
    }

    private static Reading r(UUID owner, String type, String key, long minutes, double bo, Double ib,
            Map<String, String> attributes) {
        return new Reading(owner, type, key, T0.plusSeconds(minutes * 60), UUID.randomUUID(), bo, ib, attributes);
    }

    private static CategoryTotal category(List<CategoryTotal> totals, String name) {
        return totals.stream().filter(t -> t.category().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void itemCategoryCombinesItsFourReadings() {
        NetworthLedger ledger = new NetworthLedger();
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "INVENTORY", 0, 100, 110.0,
                Map.of("items", "12", "unpriced", "1", "lastSeen", "1234")));
        ledger.add(r(A, EventTypes.NETWORTH_VALUE_NONCOSMETIC, "INVENTORY", 0, 90, 99.0));
        ledger.add(r(A, EventTypes.NETWORTH_SOULBOUND, "INVENTORY", 0, 20, 22.0));
        ledger.add(r(A, EventTypes.NETWORTH_SOULBOUND_NONCOSMETIC, "INVENTORY", 0, 15, 16.0));
        CategoryTotal inventory = category(ledger.categories(A), "INVENTORY");
        assertThat(inventory.values()).isEqualTo(new NetworthValues(100, 110, 90, 99, 20, 22, 15, 16));
        assertThat(inventory.items()).isEqualTo(12L);
        assertThat(inventory.unpriced()).isEqualTo(1L);
        assertThat(inventory.lastSeen()).isEqualTo(1234L);
    }

    @Test
    void coinCategoriesAndMissingReadingsFillIn() {
        NetworthLedger ledger = new NetworthLedger();
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "PURSE", 0, 5_000, null));
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "PETS", 0, 300, 330.0));
        ledger.add(r(A, EventTypes.NETWORTH_SOULBOUND, "PETS", 0, 30, 33.0));
        List<CategoryTotal> totals = ledger.categories(A);
        // purse: non-cosmetic = value, insta buy = buy order when absent, soulbound 0
        assertThat(category(totals, "PURSE").values())
                .isEqualTo(new NetworthValues(5_000, 5_000, 5_000, 5_000, 0, 0, 0, 0));
        // no non-cosmetic reading: no cosmetics, the non-cosmetic soulbound part = the soulbound part
        assertThat(category(totals, "PETS").values()).isEqualTo(new NetworthValues(300, 330, 300, 330, 30, 33, 30, 33));
        assertThat(NetworthLedger.sum(totals)).isEqualTo(new NetworthValues(5_300, 5_330, 5_300, 5_330, 30, 33, 30, 33));
        // display order
        assertThat(totals).extracting(CategoryTotal::category).containsExactly("PURSE", "PETS");
    }

    @Test
    void newestReadingWinsWhateverTheOrder() {
        NetworthLedger ledger = new NetworthLedger();
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "PURSE", 10, 200, null));
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "PURSE", 0, 100, null));
        assertThat(category(ledger.categories(A), "PURSE").values().valueBo()).isEqualTo(200);
        assertThat(category(ledger.categories(A), "PURSE").readAt()).isEqualTo(T0.plusSeconds(600));
    }

    @Test
    void unknownCategoriesAndTypesAreIgnored() {
        NetworthLedger ledger = new NetworthLedger();
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "NOT_A_CATEGORY", 0, 1, null));
        ledger.add(r(A, "coins.purse", "PURSE", 0, 1, null));
        assertThat(ledger.hasNoCategories()).isTrue();
    }

    @Test
    void coopTotalCountsTheCoopBankOnce() {
        NetworthLedger ledger = new NetworthLedger();
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "BANK_COOP", 0, 1_000, null));
        ledger.add(r(B, EventTypes.NETWORTH_VALUE, "BANK_COOP", 5, 1_200, null));
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "BANK_PERSONAL", 0, 50, null));
        ledger.add(r(B, EventTypes.NETWORTH_VALUE, "BANK_PERSONAL", 0, 70, null));
        ledger.add(r(A, EventTypes.NETWORTH_VALUE, "SACKS", 0, 10, 12.0, Map.of("items", "3", "lastSeen", "500")));
        ledger.add(r(B, EventTypes.NETWORTH_VALUE, "SACKS", 0, 20, 24.0, Map.of("items", "4", "lastSeen", "400")));
        List<CategoryTotal> coop = ledger.combined(List.of(A, B));
        // the newest co-op bank reading of any member, not the sum
        assertThat(category(coop, "BANK_COOP").values().valueBo()).isEqualTo(1_200);
        assertThat(category(coop, "BANK_PERSONAL").values().valueBo()).isEqualTo(120);
        CategoryTotal sacks = category(coop, "SACKS");
        assertThat(sacks.values().valueIb()).isEqualTo(36);
        assertThat(sacks.items()).isEqualTo(7L);
        assertThat(sacks.lastSeen()).isEqualTo(400L);
        assertThat(NetworthLedger.sum(coop).valueBo()).isEqualTo(1_200 + 120 + 30);
        // a member's own view keeps their own co-op bank reading
        assertThat(category(ledger.categories(A), "BANK_COOP").values().valueBo()).isEqualTo(1_000);
    }

    @Test
    void containersKeepTheNewestReadingAndItsReadAt() {
        NetworthLedger ledger = new NetworthLedger();
        ledger.add(r(A, EventTypes.NETWORTH_CONTAINER, "ENDER_CHEST_3", 0, 20, 5_000.0,
                Map.of("readAt", "777", "source", "MENU")));
        ledger.add(r(A, EventTypes.NETWORTH_CONTAINER, "BACKPACK_1", 3, 5, 100.0));
        assertThat(ledger.containers(A)).containsExactly(
                new NetworthLedger.ContainerState(A, "BACKPACK_1", 5L, 100.0, T0.plusSeconds(180).toEpochMilli(), null),
                new NetworthLedger.ContainerState(A, "ENDER_CHEST_3", 20L, 5_000.0, 777L, "MENU"));
        assertThat(ledger.hasNoCategories()).isTrue();
    }
}
