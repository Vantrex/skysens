package de.vantrex.skysens.backend.coop.application.service;

import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.coop.application.port.in.RevokeGrantsUseCase;
import de.vantrex.skysens.backend.coop.application.port.out.CoopShareRepository;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Share grants as other features see them: who may read whose data, and revoking an owner's grants. */
@Service
public class CoopGrantService implements CoopGrantQuery, RevokeGrantsUseCase {

    private final CoopShareRepository shares;

    CoopGrantService(CoopShareRepository shares) {
        this.shares = shares;
    }

    @Override
    public List<UUID> ownersSharingWith(UUID member, UUID profileId) {
        return shares.ownersSharingWith(member, profileId);
    }

    @Override
    public Set<UUID> profilesWithGrants(UUID player) {
        return shares.profilesWithGrants(player);
    }

    @Override
    public void revokeAll(UUID owner) {
        shares.deleteOwned(owner);
    }

    @Override
    public void revoke(UUID owner, UUID profileId) {
        shares.deleteOwned(owner, profileId);
    }
}
