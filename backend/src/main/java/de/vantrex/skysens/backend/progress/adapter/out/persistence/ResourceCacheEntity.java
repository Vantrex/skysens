package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A row of {@code hypixel_resource_cache} (schema: Flyway V5). Written only by the native upsert of the adapter. */
@Entity
@Table(name = "hypixel_resource_cache")
class ResourceCacheEntity {

    @Id
    @Column(name = "name", length = 32)
    private String name;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    /** {@code JSONB}: for {@code catalogs}, {@link CatalogsJson}. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "data", nullable = false)
    private String data;

    protected ResourceCacheEntity() {
    }

    Instant fetchedAt() {
        return fetchedAt;
    }

    String data() {
        return data;
    }
}
