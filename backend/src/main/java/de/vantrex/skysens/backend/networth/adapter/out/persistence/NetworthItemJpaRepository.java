package de.vantrex.skysens.backend.networth.adapter.out.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to {@code networth_item}: deletes (pages and the upsert are in the adapter). */
interface NetworthItemJpaRepository extends JpaRepository<NetworthItemEntity, NetworthItemEntity.Key> {

    @Modifying
    @Transactional
    @Query("DELETE FROM NetworthItemEntity i WHERE i.id.playerUuid = :player")
    int deleteByPlayer(UUID player);

    @Modifying
    @Transactional
    @Query("DELETE FROM NetworthItemEntity i WHERE i.id.playerUuid = :player AND i.id.profileId = :profile")
    int deleteByPlayerAndProfile(UUID player, UUID profile);
}
