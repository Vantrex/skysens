package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Spring Data access to {@code premium_player}. */
interface PremiumJpaRepository extends JpaRepository<PremiumPlayerEntity, UUID> {

    @Query("SELECT p.uuid FROM PremiumPlayerEntity p ORDER BY p.uuid")
    List<UUID> findAllIds();
}
