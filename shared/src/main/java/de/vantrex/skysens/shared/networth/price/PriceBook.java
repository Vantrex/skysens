package de.vantrex.skysens.shared.networth.price;

import java.util.Map;
import java.util.OptionalDouble;

/**
 * Market price per item id, as SkyHelper-Networth's {@code prices} map: Hypixel ids, {@code ENCHANTMENT_<NAME>_<LVL>},
 * {@code LVL_<1|100|200>_<TIER>_<PET>}, {@code <ID>_SKINNED_<SKIN>}, {@code RUNE_<TYPE>_<TIER>}, {@code ESSENCE_<TYPE>},
 * ... Ids are upper case. Absent or 0 means "no price".
 */
@FunctionalInterface
public interface PriceBook {

    /** A book without prices. */
    PriceBook EMPTY = id -> OptionalDouble.empty();

    /** The price of one unit, or empty if unknown. */
    OptionalDouble price(String id);

    /** A book over a fixed map (tests, cached copies). */
    static PriceBook of(Map<String, ? extends Number> prices) {
        return id -> {
            Number price = prices.get(id);
            return price == null ? OptionalDouble.empty() : OptionalDouble.of(price.doubleValue());
        };
    }
}
