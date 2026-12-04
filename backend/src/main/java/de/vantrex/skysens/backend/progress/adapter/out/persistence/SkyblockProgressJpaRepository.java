package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to {@code skyblock_progress}. */
interface SkyblockProgressJpaRepository extends JpaRepository<SkyblockProgressEntity, UUID> {

    @Modifying
    @Transactional
    @Query("UPDATE SkyblockProgressEntity p SET p.lastReadAt = :at WHERE p.player = :player")
    int touch(UUID player, Instant at);

    @Modifying
    @Transactional
    @Query("DELETE FROM SkyblockProgressEntity p WHERE p.player = :player")
    int deleteByPlayer(UUID player);

    @Modifying
    @Transactional
    @Query("DELETE FROM SkyblockProgressEntity p WHERE p.lastReadAt < :before")
    int deleteUnreadBefore(Instant before);
}
