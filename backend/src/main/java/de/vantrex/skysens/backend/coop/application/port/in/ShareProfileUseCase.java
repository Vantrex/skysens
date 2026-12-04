package de.vantrex.skysens.backend.coop.application.port.in;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.shared.bi.api.CoopStateDto;
import de.vantrex.skysens.shared.bi.api.ShareResult;
import java.util.List;
import java.util.UUID;

/** Co-op share grants of the caller, see {@code docs/architecture/bi.md#co-op-sharing}. */
public interface ShareProfileUseCase {

    /** {@code GET /coop/{profileId}}: whom the caller shares the profile with and who shares it with the caller. */
    CoopStateDto state(AuthenticatedPlayer caller, UUID profileId);

    /**
     * {@code PUT /coop/{profileId}/share}: replaces the caller's grant with the named members ({@code null} is a 400,
     * empty stops sharing).
     */
    ShareResult share(AuthenticatedPlayer caller, UUID profileId, List<String> members);
}
