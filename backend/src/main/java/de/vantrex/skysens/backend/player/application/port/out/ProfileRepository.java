package de.vantrex.skysens.backend.player.application.port.out;

import de.vantrex.skysens.backend.player.domain.Profile;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The {@code profile} table. */
public interface ProfileRepository {

    /** See {@link de.vantrex.skysens.backend.player.application.port.in.TrackProfilesUseCase#touch}. */
    void touch(UUID player, UUID profileId, Instant earliest, Instant latest, String name, Instant nameAt);

    /** The player's profiles, most recently seen first. */
    List<Profile> list(UUID player);

    /** Deletes all of the player's profiles. */
    int deleteAll(UUID player);

    /** Deletes one of the player's profiles. */
    int delete(UUID player, UUID profileId);
}
