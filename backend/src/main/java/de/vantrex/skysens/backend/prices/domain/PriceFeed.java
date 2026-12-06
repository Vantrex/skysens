package de.vantrex.skysens.backend.prices.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * The copy of a feed the backend serves.
 *
 * @param name      which feed
 * @param fetchedAt the last successful download (the content may be older when it didn't change)
 * @param etag      strong validator of the content, quoted ({@code "<hex>"})
 * @param gzip      the JSON body, gzipped. Never modified after construction
 */
public record PriceFeed(PriceFeedName name, Instant fetchedAt, String etag, byte[] gzip) {

    public PriceFeed {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(fetchedAt, "fetchedAt");
        Objects.requireNonNull(etag, "etag");
        Objects.requireNonNull(gzip, "gzip");
    }

    /** The same content, confirmed by a later download. */
    public PriceFeed confirmedAt(Instant at) {
        return new PriceFeed(name, at, etag, gzip);
    }

    @Override
    public String toString() {
        return "PriceFeed[" + name.key() + ", fetchedAt=" + fetchedAt + ", etag=" + etag + ", " + gzip.length
                + " bytes gzipped]";
    }
}
