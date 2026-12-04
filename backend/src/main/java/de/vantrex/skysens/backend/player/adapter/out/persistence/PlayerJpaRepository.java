package de.vantrex.skysens.backend.player.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Spring Data access to {@code player}. */
interface PlayerJpaRepository extends JpaRepository<PlayerEntity, UUID> {

    /** {@code [uuid, name]} of the given players that exist. */
    @Query("SELECT p.uuid, p.name FROM PlayerEntity p WHERE p.uuid IN :uuids")
    List<Object[]> findNames(Collection<UUID> uuids);
}
