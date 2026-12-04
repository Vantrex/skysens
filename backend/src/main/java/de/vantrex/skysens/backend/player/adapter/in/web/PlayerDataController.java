package de.vantrex.skysens.backend.player.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.player.application.port.in.DeletePlayerDataUseCase;
import de.vantrex.skysens.backend.player.application.port.in.ListProfilesUseCase;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.DeleteResult;
import de.vantrex.skysens.shared.bi.api.ProfileDto;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/profiles} and {@code DELETE /api/v1/me/data}: the caller's own profiles and data. */
@RestController
public class PlayerDataController {

    private final ListProfilesUseCase profiles;
    private final DeletePlayerDataUseCase data;

    PlayerDataController(ListProfilesUseCase profiles, DeletePlayerDataUseCase data) {
        this.profiles = profiles;
        this.data = data;
    }

    @GetMapping(ApiPaths.PROFILES)
    public List<ProfileDto> profiles(AuthenticatedPlayer player) {
        return profiles.profiles(player.uuid());
    }

    /** See {@link DeletePlayerDataUseCase#deleteData}. */
    @DeleteMapping(ApiPaths.ME_DATA)
    public DeleteResult deleteMyData(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile) {
        return new DeleteResult(data.deleteData(player.uuid(), ProfileFilter.parse(profile)));
    }
}
