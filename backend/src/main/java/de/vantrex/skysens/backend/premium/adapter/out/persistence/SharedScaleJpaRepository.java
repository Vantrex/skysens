package de.vantrex.skysens.backend.premium.adapter.out.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to {@code shared_player_scale}. */
interface SharedScaleJpaRepository extends JpaRepository<SharedScaleEntity, UUID> {

    /** The scales of players who are premium now; the join is what ends sharing when premium is removed. */
    @Query("SELECT s FROM SharedScaleEntity s JOIN PremiumPlayerEntity p ON p.uuid = s.uuid ORDER BY s.uuid")
    List<SharedScaleEntity> findPremium();

    @Modifying
    @Transactional
    @Query("DELETE FROM SharedScaleEntity s WHERE s.uuid = :player")
    int deleteByPlayer(UUID player);
}
