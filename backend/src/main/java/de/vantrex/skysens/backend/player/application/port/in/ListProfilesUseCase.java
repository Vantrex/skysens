package de.vantrex.skysens.backend.player.application.port.in;

import de.vantrex.skysens.shared.bi.api.ProfileDto;
import java.util.List;
import java.util.UUID;

/** {@code GET /profiles}: the player's known profiles. */
public interface ListProfilesUseCase {

    /**
     * The player's profiles, most recently seen first. {@code coop} is true when the player shares the profile or a
     * co-op member shares it with them.
     */
    List<ProfileDto> profiles(UUID player);
}
