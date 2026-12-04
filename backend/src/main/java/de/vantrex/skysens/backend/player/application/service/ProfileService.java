package de.vantrex.skysens.backend.player.application.service;

import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.player.application.port.in.ListProfilesUseCase;
import de.vantrex.skysens.backend.player.application.port.in.TrackProfilesUseCase;
import de.vantrex.skysens.backend.player.application.port.out.ProfileRepository;
import de.vantrex.skysens.shared.bi.api.ProfileDto;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The SkyBlock profiles players have events for. */
@Service
public class ProfileService implements TrackProfilesUseCase, ListProfilesUseCase {

    private final ProfileRepository profiles;
    private final CoopGrantQuery grants;

    ProfileService(ProfileRepository profiles, CoopGrantQuery grants) {
        this.profiles = profiles;
        this.grants = grants;
    }

    @Override
    public void touch(UUID player, UUID profileId, Instant earliest, Instant latest, String name, Instant nameAt) {
        profiles.touch(player, profileId, earliest, latest, name, nameAt);
    }

    @Override
    public List<ProfileDto> profiles(UUID player) {
        Set<UUID> coop = grants.profilesWithGrants(player);
        return profiles.list(player).stream()
                .map(p -> new ProfileDto(p.profileId().toString(), p.name(), p.firstSeen().toEpochMilli(),
                        p.lastSeen().toEpochMilli(), coop.contains(p.profileId())))
                .toList();
    }
}
