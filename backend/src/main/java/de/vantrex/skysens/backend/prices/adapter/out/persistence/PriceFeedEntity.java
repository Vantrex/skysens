package de.vantrex.skysens.backend.prices.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A row of {@code price_feed} (schema: Flyway V6). Written only by the native upsert of the adapter. */
@Entity
@Table(name = "price_feed")
class PriceFeedEntity {

    @Id
    @Column(name = "name", length = 32)
    private String name;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    @Column(name = "etag", nullable = false, length = 64)
    private String etag;

    /** {@code BYTEA}: the gzipped JSON body. */
    @Column(name = "data", nullable = false)
    private byte[] data;

    protected PriceFeedEntity() {
    }

    Instant fetchedAt() {
        return fetchedAt;
    }

    String etag() {
        return etag;
    }

    byte[] data() {
        return data;
    }
}
