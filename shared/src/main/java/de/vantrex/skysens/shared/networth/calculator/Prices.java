package de.vantrex.skysens.shared.networth.calculator;

import de.vantrex.skysens.shared.networth.price.PriceBook;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * SkyHelper's {@code prices} object over a {@link PriceBook}, for one run: {@code prices[id] ?? 0} is {@link #get},
 * {@code if (prices[id])} is {@link #has}. Lookups are cached for the run. Not thread-safe; one instance per run.
 */
public final class Prices {

    private final PriceBook book;
    private final Map<String, OptionalDouble> cache = new HashMap<>();

    public Prices(PriceBook book) {
        this.book = book;
    }

    /** The price, or empty ({@code undefined}). */
    public OptionalDouble find(String id) {
        if (id == null) {
            return OptionalDouble.empty();
        }
        OptionalDouble cached = cache.get(id);
        if (cached == null) {
            cached = book.price(id);
            cache.put(id, cached);
        }
        return cached;
    }

    /** {@code prices[id] ?? 0}. */
    public double get(String id) {
        OptionalDouble price = find(id);
        return price.isPresent() ? price.getAsDouble() : 0;
    }

    /** {@code Boolean(prices[id])}: present, not 0, not NaN. */
    public boolean has(String id) {
        return Js.truthy(get(id));
    }
}
