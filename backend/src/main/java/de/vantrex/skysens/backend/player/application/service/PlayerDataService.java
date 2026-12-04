package de.vantrex.skysens.backend.player.application.service;

import de.vantrex.skysens.backend.coop.application.port.in.RevokeGrantsUseCase;
import de.vantrex.skysens.backend.event.application.port.in.DeleteEventsUseCase;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.player.application.port.in.DeletePlayerDataUseCase;
import de.vantrex.skysens.backend.player.application.port.out.ProfileRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes a player's data on request ({@code DELETE /me/data}). */
@Service
public class PlayerDataService implements DeletePlayerDataUseCase {

    private final DeleteEventsUseCase events;
    private final ProfileRepository profiles;
    private final RevokeGrantsUseCase grants;

    PlayerDataService(DeleteEventsUseCase events, ProfileRepository profiles, RevokeGrantsUseCase grants) {
        this.events = events;
        this.profiles = profiles;
        this.grants = grants;
    }

    @Override
    @Transactional
    public long deleteData(UUID player, ProfileFilter filter) {
        long deleted = events.delete(player, filter);
        switch (filter) {
            case ProfileFilter.Any any -> {
                profiles.deleteAll(player);
                grants.revokeAll(player);
            }
            case ProfileFilter.Id id -> {
                profiles.delete(player, id.profileId());
                grants.revoke(player, id.profileId());
            }
            case ProfileFilter.Unknown unknown -> {
            }
        }
        return deleted;
    }
}
