package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;
import de.vantrex.skysens.shared.networth.price.BazaarPrices;
import de.vantrex.skysens.shared.networth.price.NetworthPriceBook;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import de.vantrex.skysens.shared.networth.price.PriceSource;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworthPriceBookTest {

    /** ENCHANTED_DIAMOND: buy order 150, insta buy 170. EMPTY_ORDERS: a product without orders. */
    private static final BazaarPrices BAZAAR = new BazaarPrices() {
        @Override
        public OptionalDouble buyOrder(String id) {
            return switch (id) {
                case "ENCHANTED_DIAMOND" -> OptionalDouble.of(150);
                case "EMPTY_ORDERS" -> OptionalDouble.of(0);
                default -> OptionalDouble.empty();
            };
        }

        @Override
        public OptionalDouble instaBuy(String id) {
            return id.equals("ENCHANTED_DIAMOND") ? OptionalDouble.of(170) : OptionalDouble.empty();
        }
    };
    private static final PriceBook MARKET = PriceBook.of(Map.of("ENCHANTED_DIAMOND", 160, "HYPERION", 9e8,
            "EMPTY_ORDERS", 42, "ZERO", 0));
    private static final PriceBook LOWEST_BIN = PriceBook.of(Map.of("HYPERION", 8e8, "ONLY_BIN", 1234, "ZERO", 5));

    private static NetworthPriceBook book(NetworthPriceMode mode) {
        return NetworthPriceBook.builder().bazaar(BAZAAR, mode).market(MARKET).lowestBin(LOWEST_BIN).build();
    }

    @Test
    void bazaarFollowsTheMode() {
        assertEquals(150, book(NetworthPriceMode.BO).price("ENCHANTED_DIAMOND").getAsDouble());
        assertEquals(170, book(NetworthPriceMode.IB).price("ENCHANTED_DIAMOND").getAsDouble());
        assertEquals(PriceSource.BAZAAR, book(NetworthPriceMode.BO).source("ENCHANTED_DIAMOND"));
    }

    @Test
    void marketThenLowestBin() {
        assertEquals(9e8, book(NetworthPriceMode.IB).price("HYPERION").getAsDouble(), "mode doesn't matter off bazaar");
        assertEquals(PriceSource.MARKET, book(NetworthPriceMode.BO).source("HYPERION"));
        assertEquals(1234, book(NetworthPriceMode.BO).price("ONLY_BIN").getAsDouble());
        assertEquals(PriceSource.LOWEST_BIN, book(NetworthPriceMode.BO).source("ONLY_BIN"));
    }

    @Test
    void nonPositivePricesFallThrough() {
        assertEquals(42, book(NetworthPriceMode.BO).price("EMPTY_ORDERS").getAsDouble(), "bazaar without orders");
        assertEquals(5, book(NetworthPriceMode.BO).price("ZERO").getAsDouble(), "market 0");
        assertTrue(book(NetworthPriceMode.BO).price("UNKNOWN").isEmpty());
        assertEquals(PriceSource.NONE, book(NetworthPriceMode.BO).source("UNKNOWN"));
    }

    @Test
    void defaultsAreEmpty() {
        assertTrue(NetworthPriceBook.builder().build().price("HYPERION").isEmpty());
    }
}
