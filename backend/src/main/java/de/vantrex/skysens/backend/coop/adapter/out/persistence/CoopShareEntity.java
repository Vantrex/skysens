package de.vantrex.skysens.backend.coop.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A row of {@code coop_share} (schema: Flyway V2): one member the owner shares one profile with. */
@Entity
@Table(name = "coop_share")
class CoopShareEntity implements Persistable<CoopShareEntity.Key> {

    /** Primary key {@code (profile_id, owner_uuid, member_uuid)}. */
    @Embeddable
    record Key(@Column(name = "profile_id") UUID profileId, @Column(name = "owner_uuid") UUID ownerUuid,
               @Column(name = "member_uuid") UUID memberUuid) implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "member_name", nullable = false, length = 16)
    private String memberName;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;

    /** Rows are only ever inserted new (a grant is replaced by delete and insert), so save() never needs a merge. */
    @Transient
    private boolean fresh;

    protected CoopShareEntity() {
    }

    CoopShareEntity(Key id, String memberName, Instant grantedAt) {
        this.id = id;
        this.memberName = memberName;
        this.grantedAt = grantedAt;
        this.fresh = true;
    }

    @Override
    public Key getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    String memberName() {
        return memberName;
    }
}
