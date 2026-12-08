package de.vantrex.skysens.backend.networth.domain.api;

import de.vantrex.skysens.shared.networth.price.BazaarPrices;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * Bazaar prices from Hypixel's public bazaar resource (no key), as the mod's {@code BazaarOrderBook} reads them: buy
 * order = the top of {@code sell_summary} (highest buy order), insta buy = the top of {@code buy_summary} (lowest sell
 * offer). Both per unit; 0 or missing means none.
 */
public record BazaarQuotes(Map<String, Quote> products) implements BazaarPrices {

    public static final BazaarQuotes EMPTY = new BazaarQuotes(Map.of());

    public BazaarQuotes {
        products = Map.copyOf(products);
    }

    /** One product's top prices. */
    public record Quote(double buyOrder, double instaBuy) {
    }

    @Override
    public OptionalDouble buyOrder(String id) {
        Quote quote = products.get(id);
        return quote == null || !(quote.buyOrder() > 0) ? OptionalDouble.empty() : OptionalDouble.of(quote.buyOrder());
    }

    @Override
    public OptionalDouble instaBuy(String id) {
        Quote quote = products.get(id);
        return quote == null || !(quote.instaBuy() > 0) ? OptionalDouble.empty() : OptionalDouble.of(quote.instaBuy());
    }
}
