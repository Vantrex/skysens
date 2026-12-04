package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A row of {@code skyblock_progress} (schema: Flyway V5). Written only by the native upsert of the adapter. */
@Entity
@Table(name = "skyblock_progress")
class SkyblockProgressEntity {

    @Id
    @Column(name = "player_uuid")
    private UUID player;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    @Column(name = "last_read_at", nullable = false)
    private Instant lastReadAt;

    /** {@code JSONB}: {@link ProgressJson}. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "data", nullable = false)
    private String data;

    protected SkyblockProgressEntity() {
    }

    Instant fetchedAt() {
        return fetchedAt;
    }

    String data() {
        return data;
    }
}
