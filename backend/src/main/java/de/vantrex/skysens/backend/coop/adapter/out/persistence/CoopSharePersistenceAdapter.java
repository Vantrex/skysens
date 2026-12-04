package de.vantrex.skysens.backend.coop.adapter.out.persistence;

import de.vantrex.skysens.backend.coop.application.port.out.CoopShareRepository;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** The {@code coop_share} table, through JPA. */
@Repository
class CoopSharePersistenceAdapter implements CoopShareRepository {

    private final CoopShareJpaRepository shares;

    CoopSharePersistenceAdapter(CoopShareJpaRepository shares) {
        this.shares = shares;
    }

    @Override
    public void replace(UUID profileId, UUID owner, Collection<CoopMember> members, Instant at) {
        shares.deleteByOwnerAndProfile(owner, profileId);
        shares.saveAll(members.stream()
                .map(m -> new CoopShareEntity(new CoopShareEntity.Key(profileId, owner, m.uuid()), m.name(), at))
                .toList());
        // Writes the inserts now, so a broken row fails here and not at a later, unrelated flush.
        shares.flush();
    }

    @Override
    public List<CoopMember> grantedBy(UUID owner, UUID profileId) {
        return shares.findGrantedBy(owner, profileId).stream()
                .map(s -> new CoopMember(s.getId().memberUuid(), s.memberName()))
                .toList();
    }

    @Override
    public List<UUID> ownersSharingWith(UUID member, UUID profileId) {
        return shares.findOwnersSharingWith(member, profileId);
    }

    @Override
    public Set<UUID> profilesWithGrants(UUID player) {
        return shares.findProfilesWithGrants(player);
    }

    @Override
    public int deleteOwned(UUID owner) {
        return shares.deleteByOwner(owner);
    }

    @Override
    public int deleteOwned(UUID owner, UUID profileId) {
        return shares.deleteByOwnerAndProfile(owner, profileId);
    }
}
