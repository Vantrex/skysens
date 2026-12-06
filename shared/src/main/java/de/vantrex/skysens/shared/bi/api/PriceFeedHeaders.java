package de.vantrex.skysens.shared.bi.api;

/**
 * Response headers of {@link ApiPaths#PRICES_MARKET} and {@link ApiPaths#PRICES_CATALOG}. The market body is a flat
 * JSON object {@code id -> price} (gzip); the catalog body is a {@link NetworthCatalogResponse}.
 */
public final class PriceFeedHeaders {

    /** Epoch millis the backend downloaded the copy it serves. */
    public static final String FETCHED_AT = "X-SkySens-Fetched-At";

    private PriceFeedHeaders() {
    }
}
