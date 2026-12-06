package de.vantrex.skysens.shared.bi.api;

/**
 * Response headers of {@link ApiPaths#PRICES_MARKET} and {@link ApiPaths#PRICES_CATALOG}. The market body is a flat
 * JSON object {@code id -> price} (gzip); the catalog body is a {@link NetworthCatalogResponse}. Both carry a strong
 * {@code ETag}; a request with a matching {@code If-None-Match} gets 304 without a body. The body is sent gzipped
 * ({@code Content-Encoding: gzip}) when the request accepts gzip, else plain.
 */
public final class PriceFeedHeaders {

    /**
     * Epoch millis of the backend's last successful download of this feed. The body may be older: a download with
     * unchanged content keeps the body and its {@code ETag}.
     */
    public static final String FETCHED_AT = "X-SkySens-Fetched-At";

    private PriceFeedHeaders() {
    }
}
