package de.vantrex.skysens.shared.bi.api;

/**
 * Bazaar price mode of {@code GET /networth/items} ({@link QueryParams#MODE}, case-insensitive). Persisted names.
 * {@code BO}: buy order value ({@code amount} of the events); {@code IB}: insta buy value ({@code coins}).
 */
public enum NetworthPriceMode {
    BO,
    IB
}
