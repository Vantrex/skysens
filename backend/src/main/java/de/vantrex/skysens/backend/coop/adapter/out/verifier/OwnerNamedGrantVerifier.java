package de.vantrex.skysens.backend.coop.adapter.out.verifier;

import de.vantrex.skysens.backend.coop.application.port.out.CoopGrantVerifier;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Option A (v1): the owner's own client names the recipients from the co-op list it reads in game, and the backend
 * stores exactly those. Readers can never add themselves, so a wrong grant only exposes what the owner chose to share.
 */
@Component
class OwnerNamedGrantVerifier implements CoopGrantVerifier {

    @Override
    public List<CoopMember> verify(UUID owner, UUID profileId, List<CoopMember> members) {
        return members;
    }
}
