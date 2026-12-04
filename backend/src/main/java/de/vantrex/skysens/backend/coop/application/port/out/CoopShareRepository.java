package de.vantrex.skysens.backend.coop.application.port.out;

import de.vantrex.skysens.backend.coop.domain.CoopMember;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The {@code coop_share} table: share grants from a data owner to co-op members, per profile. */
public interface CoopShareRepository {

    /**
     * Replaces the owner's grant for the profile with {@code members} (empty = no grant). Call inside a transaction so
     * readers never see the profile half-granted.
     */
    void replace(UUID profileId, UUID owner, Collection<CoopMember> members, Instant at);

    /** Whom the owner shares the profile with, sorted by name (case-insensitive). */
    List<CoopMember> grantedBy(UUID owner, UUID profileId);

    /** The owners who share the profile with {@code member}. */
    List<UUID> ownersSharingWith(UUID member, UUID profileId);

    /** The profiles on which the player shares with someone or someone shares with the player. */
    Set<UUID> profilesWithGrants(UUID player);

    /** Deletes all grants the owner gave. */
    int deleteOwned(UUID owner);

    /** Deletes the grants the owner gave for one profile. */
    int deleteOwned(UUID owner, UUID profileId);
}
