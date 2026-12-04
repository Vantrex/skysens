package de.vantrex.skysens.backend.player.adapter.out.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to {@code profile}. */
interface ProfileJpaRepository extends JpaRepository<ProfileEntity, ProfileEntity.Key> {

    @Query("SELECT p FROM ProfileEntity p WHERE p.id.playerUuid = :player ORDER BY p.lastSeen DESC, p.id.profileId")
    List<ProfileEntity> findByPlayer(UUID player);

    @Modifying
    @Transactional
    @Query("DELETE FROM ProfileEntity p WHERE p.id.playerUuid = :player")
    int deleteByPlayer(UUID player);

    @Modifying
    @Transactional
    @Query("DELETE FROM ProfileEntity p WHERE p.id.playerUuid = :player AND p.id.profileId = :profile")
    int deleteByPlayerAndProfile(UUID player, UUID profile);
}
