package de.vantrex.skysens.shared.networth.price;

import java.util.OptionalDouble;

/**
 * Bazaar prices of one product (Hypixel id, e.g. {@code ENCHANTED_DIAMOND}, {@code ESSENCE_WITHER},
 * {@code ENCHANTMENT_SHARPNESS_6}), both per unit. Implemented by the mod over its bazaar snapshot.
 */
public interface BazaarPrices {

    /** No bazaar data. */
    BazaarPrices EMPTY = new BazaarPrices() {
        @Override
        public OptionalDouble buyOrder(String id) {
            return OptionalDouble.empty();
        }

        @Override
        public OptionalDouble instaBuy(String id) {
            return OptionalDouble.empty();
        }
    };

    /** Highest buy order (Hypixel {@code sell_summary} top), or empty if not a product or no orders. */
    OptionalDouble buyOrder(String id);

    /** Lowest sell offer, the insta buy price (Hypixel {@code buy_summary} top), or empty. */
    OptionalDouble instaBuy(String id);
}
