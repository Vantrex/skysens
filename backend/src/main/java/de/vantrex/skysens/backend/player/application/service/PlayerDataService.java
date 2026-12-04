package de.vantrex.skysens.backend.player.application.service;

import de.vantrex.skysens.backend.coop.application.port.in.RevokeGrantsUseCase;
import de.vantrex.skysens.backend.event.application.port.in.DeleteEventsUseCase;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.player.application.port.in.DeletePlayerDataUseCase;
import de.vantrex.skysens.backend.player.application.port.out.ProfileRepository;
import de.vantrex.skysens.backend.progress.application.port.in.DeleteSkyblockProgressUseCase;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes a player's data on request ({@code DELETE /me/data}). */
@Service
public class PlayerDataService implements DeletePlayerDataUseCase {

    private final DeleteEventsUseCase events;
    private final ProfileRepository profiles;
    private final RevokeGrantsUseCase grants;
    private final DeleteSkyblockProgressUseCase progress;

    PlayerDataService(DeleteEventsUseCase events, ProfileRepository profiles, RevokeGrantsUseCase grants,
            DeleteSkyblockProgressUseCase progress) {
        this.events = events;
        this.profiles = profiles;
        this.grants = grants;
        this.progress = progress;
    }

    @Override
    @Transactional
    public long deleteData(UUID player, ProfileFilter filter) {
        long deleted = events.delete(player, filter);
        switch (filter) {
            case ProfileFilter.Any any -> {
                profiles.deleteAll(player);
                grants.revokeAll(player);
                progress.delete(player);
            }
            case ProfileFilter.Id id -> {
                profiles.delete(player, id.profileId());
                grants.revoke(player, id.profileId());
                // The stored Hypixel fetch holds all the player's profiles in one row (a cache): it goes as a whole.
                progress.delete(player);
            }
            case ProfileFilter.Unknown unknown -> {
            }
        }
        return deleted;
    }
}
