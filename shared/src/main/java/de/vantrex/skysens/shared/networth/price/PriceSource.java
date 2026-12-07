package de.vantrex.skysens.shared.networth.price;

/** Where {@link NetworthPriceBook} found a price. */
public enum PriceSource {
    /** Bazaar, by the price mode. */
    BAZAAR,
    /** SkyHelper's market price list (from our backend's feed or its cached copy). */
    MARKET,
    /** The mod's lowest BIN fallback. */
    LOWEST_BIN,
    /** No market price. The engine may still use the NPC sell price for an item's base. */
    NONE
}
