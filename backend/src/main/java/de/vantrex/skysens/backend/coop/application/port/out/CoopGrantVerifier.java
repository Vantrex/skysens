package de.vantrex.skysens.backend.coop.application.port.out;

import de.vantrex.skysens.backend.coop.domain.CoopMember;
import java.util.List;
import java.util.UUID;

/**
 * Checks a share grant before it is stored: the slot for co-op verification option B (a Hypixel API check that owner
 * and members are members of the profile, see {@code docs/architecture/bi.md#verifying-co-op-membership}). It sits in
 * front of storing, so adding B is a new adapter and changes no API. Option A (v1) is the {@code OwnerNamed} adapter.
 */
public interface CoopGrantVerifier {

    /**
     * The members the owner may share the profile with; members left out are reported to the owner as not granted.
     * Never called for an empty grant (stopping to share needs no check).
     */
    List<CoopMember> verify(UUID owner, UUID profileId, List<CoopMember> members);
}
