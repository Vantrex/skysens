package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to {@code skyblock_profile_cache}. */
interface ProfileCacheJpaRepository extends JpaRepository<ProfileCacheEntity, UUID> {

    @Modifying
    @Transactional
    @Query("DELETE FROM ProfileCacheEntity p WHERE p.fetchedAt < :before")
    int deleteFetchedBefore(Instant before);
}
