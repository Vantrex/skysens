package de.vantrex.skysens.backend.coop.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.backend.coop.application.port.in.ShareProfileUseCase;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.CoopStateDto;
import de.vantrex.skysens.shared.bi.api.ShareRequest;
import de.vantrex.skysens.shared.bi.api.ShareResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/coop/{profileId}} and {@code PUT /api/v1/coop/{profileId}/share}, see {@link ShareProfileUseCase}. */
@RestController
public class CoopController {

    private static final String PROFILE_ID = "profileId";

    private final ShareProfileUseCase coop;

    CoopController(ShareProfileUseCase coop) {
        this.coop = coop;
    }

    @GetMapping(ApiPaths.COOP_PROFILE)
    public CoopStateDto state(AuthenticatedPlayer player, @PathVariable("profileId") String profileId) {
        return coop.state(player, Params.uuid(PROFILE_ID, profileId));
    }

    @PutMapping(ApiPaths.COOP_SHARE)
    public ShareResult share(AuthenticatedPlayer player, @PathVariable("profileId") String profileId,
            @RequestBody(required = false) ShareRequest request) {
        return coop.share(player, Params.uuid(PROFILE_ID, profileId), request == null ? null : request.members());
    }
}
