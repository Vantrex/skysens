package de.vantrex.skysens.backend.networth.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to {@code networth_sync}: reads and deletes (the upsert is native). */
interface NetworthSyncJpaRepository extends JpaRepository<NetworthSyncEntity, NetworthSyncEntity.Key> {

    @Query("SELECT s FROM NetworthSyncEntity s WHERE s.id.playerUuid IN :owners AND s.id.profileId = :profile")
    List<NetworthSyncEntity> findOwners(Collection<UUID> owners, UUID profile);

    @Modifying
    @Transactional
    @Query("DELETE FROM NetworthSyncEntity s WHERE s.id.playerUuid = :player")
    int deleteByPlayer(UUID player);

    @Modifying
    @Transactional
    @Query("DELETE FROM NetworthSyncEntity s WHERE s.id.playerUuid = :player AND s.id.profileId = :profile")
    int deleteByPlayerAndProfile(UUID player, UUID profile);
}
