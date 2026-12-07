package de.vantrex.skysens.backend.networth.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** A row of {@code networth_item} (schema: Flyway V7). Written only by the native upsert of the adapter. */
@Entity
@Table(name = "networth_item")
class NetworthItemEntity {

    @Embeddable
    record Key(@Column(name = "player_uuid") UUID playerUuid, @Column(name = "profile_id") UUID profileId,
            @Column(name = "identity", length = 64) String identity) implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "item_id", length = 128)
    private String itemId;

    @Column(name = "name", length = 256)
    private String name;

    @Column(name = "container", length = 64)
    private String container;

    @Column(name = "count", nullable = false)
    private long count;

    @Column(name = "value_bo", nullable = false)
    private double valueBo;

    @Column(name = "value_ib", nullable = false)
    private double valueIb;

    @Column(name = "value_nc_bo", nullable = false)
    private double valueNcBo;

    @Column(name = "value_nc_ib", nullable = false)
    private double valueNcIb;

    @Column(name = "soulbound_bo", nullable = false)
    private double soulboundBo;

    @Column(name = "soulbound_ib", nullable = false)
    private double soulboundIb;

    @Column(name = "soulbound", nullable = false)
    private boolean soulbound;

    @Column(name = "cosmetic", nullable = false)
    private boolean cosmetic;

    @Column(name = "unpriced", nullable = false)
    private boolean unpriced;

    @Column(name = "level")
    private Integer level;

    @Column(name = "last_seq", nullable = false)
    private long lastSeq;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NetworthItemEntity() {
    }

    Key id() {
        return id;
    }

    String itemId() {
        return itemId;
    }

    String name() {
        return name;
    }

    String container() {
        return container;
    }

    long count() {
        return count;
    }

    double valueBo() {
        return valueBo;
    }

    double valueIb() {
        return valueIb;
    }

    double valueNcBo() {
        return valueNcBo;
    }

    double valueNcIb() {
        return valueNcIb;
    }

    double soulboundBo() {
        return soulboundBo;
    }

    double soulboundIb() {
        return soulboundIb;
    }

    boolean soulbound() {
        return soulbound;
    }

    boolean cosmetic() {
        return cosmetic;
    }

    boolean unpriced() {
        return unpriced;
    }

    Integer level() {
        return level;
    }
}
