package de.vantrex.skysens.backend.networth.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** A row of {@code networth_sync} (schema: Flyway V7). Written only by the native upsert of the adapter. */
@Entity
@Table(name = "networth_sync")
class NetworthSyncEntity {

    @Embeddable
    record Key(@Column(name = "player_uuid") UUID playerUuid, @Column(name = "profile_id") UUID profileId)
            implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "seq")
    private Long seq;

    @Column(name = "out_of_sync_since")
    private Instant outOfSyncSince;

    @Column(name = "error_seq")
    private Long errorSeq;

    @Column(name = "last_full_at")
    private Instant lastFullAt;

    @Column(name = "last_reading_at")
    private Instant lastReadingAt;

    protected NetworthSyncEntity() {
    }

    Key id() {
        return id;
    }

    Long seq() {
        return seq;
    }

    Instant outOfSyncSince() {
        return outOfSyncSince;
    }

    Long errorSeq() {
        return errorSeq;
    }

    Instant lastFullAt() {
        return lastFullAt;
    }

    Instant lastReadingAt() {
        return lastReadingAt;
    }
}
