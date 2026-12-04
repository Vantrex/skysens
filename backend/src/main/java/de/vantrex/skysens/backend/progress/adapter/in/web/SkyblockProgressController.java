package de.vantrex.skysens.backend.progress.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.backend.progress.application.port.in.GetSkyblockProgressUseCase;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/me/skyblock/progress}: the caller's collections and crafted minions from the Hypixel API. There
 * is deliberately no player parameter: the backend only ever fetches the logged-in player (the token's subject).
 */
@RestController
public class SkyblockProgressController {

    private final GetSkyblockProgressUseCase progress;

    SkyblockProgressController(GetSkyblockProgressUseCase progress) {
        this.progress = progress;
    }

    @GetMapping(ApiPaths.ME_SKYBLOCK_PROGRESS)
    public SkyblockProgressDto progress(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile) {
        return progress.progress(player.uuid(), profile == null ? null : Params.uuid(QueryParams.PROFILE, profile));
    }
}
