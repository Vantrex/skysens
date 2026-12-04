package de.vantrex.skysens.backend.event.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to {@code event} for the write side (deletes). */
interface EventJpaRepository extends JpaRepository<EventEntity, EventEntity.Key> {

    /**
     * {@code [sessionId, eventId, profileId]} of every event of the player's sessions that contain an event of
     * {@code profile}, in session and time order.
     */
    @Query("SELECT e.sessionId, e.id.eventId, e.profileId FROM EventEntity e WHERE e.id.playerUuid = :player "
            + "AND e.sessionId IN (SELECT s.sessionId FROM EventEntity s WHERE s.id.playerUuid = :player "
            + "AND s.profileId = :profile) ORDER BY e.sessionId, e.occurredAt, e.id.eventId")
    List<Object[]> findSessionEventsOfProfile(UUID player, UUID profile);

    @Modifying
    @Transactional
    @Query("DELETE FROM EventEntity e WHERE e.id.playerUuid = :player")
    int deleteByPlayer(UUID player);

    @Modifying
    @Transactional
    @Query("DELETE FROM EventEntity e WHERE e.id.playerUuid = :player AND e.profileId IS NULL")
    int deleteByPlayerWithoutProfile(UUID player);

    @Modifying
    @Transactional
    @Query("DELETE FROM EventEntity e WHERE e.id.playerUuid = :player AND e.profileId = :profile")
    int deleteByPlayerAndProfile(UUID player, UUID profile);

    @Modifying
    @Transactional
    @Query("DELETE FROM EventEntity e WHERE e.id.playerUuid = :player AND e.id.eventId IN :eventIds")
    int deleteByPlayerAndEventIds(UUID player, Collection<UUID> eventIds);
}
