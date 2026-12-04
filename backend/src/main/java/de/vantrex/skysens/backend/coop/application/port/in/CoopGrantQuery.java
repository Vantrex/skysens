package de.vantrex.skysens.backend.coop.application.port.in;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Who may read whose data: the access decisions of the read endpoints rest on this. */
public interface CoopGrantQuery {

    /** The owners who share {@code profileId} with {@code member}. */
    List<UUID> ownersSharingWith(UUID member, UUID profileId);

    /** The profiles on which the player shares with someone or someone shares with the player. */
    Set<UUID> profilesWithGrants(UUID player);
}
