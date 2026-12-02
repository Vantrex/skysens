package de.vantrex.skysens.backend.coop;

import java.util.List;
import java.util.UUID;

/**
 * Checks a share grant before it is stored: the slot for co-op verification option B (a Hypixel API check that owner
 * and members are members of the profile, see {@code docs/architecture/bi.md#verifying-co-op-membership}). It sits in
 * front of storing, so adding B changes no API.
 */
public interface CoopGrantVerifier {

    /**
     * The members the owner may share the profile with; members left out are reported to the owner as not granted.
     * Never called for an empty grant (stopping to share needs no check).
     */
    List<CoopShareRepository.Member> verify(UUID owner, UUID profileId, List<CoopShareRepository.Member> members);

    /**
     * Option A (v1): the owner's own client names the recipients from the co-op list it reads in game, and the
     * backend stores exactly those. Readers can never add themselves, so a wrong grant only exposes what the owner
     * chose to share.
     */
    final class OwnerNamed implements CoopGrantVerifier {
        @Override
        public List<CoopShareRepository.Member> verify(UUID owner, UUID profileId,
                List<CoopShareRepository.Member> members) {
            return members;
        }
    }
}
