package de.vantrex.skysens.backend.prices.domain;

/** The two feeds. {@link #key()} is the persisted row name in {@code price_feed}: never rename it. */
public enum PriceFeedName {
    /** SkyHelper's market prices ({@code pricesV2.json}): a flat {@code id -> price} map. */
    MARKET("market"),
    /** Hypixel's items resource, reduced to what the valuation engine needs. */
    CATALOG("catalog");

    private final String key;

    PriceFeedName(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
