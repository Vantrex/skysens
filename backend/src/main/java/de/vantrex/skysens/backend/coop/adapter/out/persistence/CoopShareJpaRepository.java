package de.vantrex.skysens.backend.coop.adapter.out.persistence;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to {@code coop_share}. */
interface CoopShareJpaRepository extends JpaRepository<CoopShareEntity, CoopShareEntity.Key> {

    @Query("SELECT s FROM CoopShareEntity s WHERE s.id.ownerUuid = :owner AND s.id.profileId = :profile "
            + "ORDER BY LOWER(s.memberName), s.id.memberUuid")
    List<CoopShareEntity> findGrantedBy(UUID owner, UUID profile);

    @Query("SELECT s.id.ownerUuid FROM CoopShareEntity s WHERE s.id.memberUuid = :member AND s.id.profileId = :profile "
            + "ORDER BY s.id.ownerUuid")
    List<UUID> findOwnersSharingWith(UUID member, UUID profile);

    @Query("SELECT DISTINCT s.id.profileId FROM CoopShareEntity s "
            + "WHERE s.id.ownerUuid = :player OR s.id.memberUuid = :player")
    Set<UUID> findProfilesWithGrants(UUID player);

    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("DELETE FROM CoopShareEntity s WHERE s.id.ownerUuid = :owner")
    int deleteByOwner(UUID owner);

    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("DELETE FROM CoopShareEntity s WHERE s.id.ownerUuid = :owner AND s.id.profileId = :profile")
    int deleteByOwnerAndProfile(UUID owner, UUID profile);
}
