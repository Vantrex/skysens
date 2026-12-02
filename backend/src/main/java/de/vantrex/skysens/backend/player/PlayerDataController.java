package de.vantrex.skysens.backend.player;

import de.vantrex.skysens.backend.auth.AuthenticatedPlayer;
import de.vantrex.skysens.backend.coop.CoopShareRepository;
import de.vantrex.skysens.backend.event.EventRepository;
import de.vantrex.skysens.backend.query.EventScope;
import de.vantrex.skysens.backend.query.ProfileFilter;
import de.vantrex.skysens.backend.query.QueryParser;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.DeleteResult;
import de.vantrex.skysens.shared.bi.api.ProfileDto;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/profiles} and {@code DELETE /api/v1/me/data}: the caller's own profiles and data. */
@RestController
public class PlayerDataController {

    private final ProfileRepository profiles;
    private final EventRepository events;
    private final CoopShareRepository shares;

    public PlayerDataController(ProfileRepository profiles, EventRepository events, CoopShareRepository shares) {
        this.profiles = profiles;
        this.events = events;
        this.shares = shares;
    }

    /** {@code coop} is true when the player shares the profile or a co-op member shares it with them. */
    @GetMapping(ApiPaths.PROFILES)
    public List<ProfileDto> profiles(AuthenticatedPlayer player) {
        Set<UUID> coop = shares.profilesWithGrants(player.uuid());
        return profiles.list(player.uuid()).stream()
                .map(p -> new ProfileDto(p.profileId().toString(), p.name(), p.firstSeen().toEpochMilli(),
                        p.lastSeen().toEpochMilli(), coop.contains(p.profileId())))
                .toList();
    }

    /**
     * Deletes the caller's events (all, one profile, or with {@code profile=unknown} those without a profile) and the
     * matching profile rows. One profile includes the events without a profile that belong to it (a
     * {@code session.start} recorded before the profile was known, see {@link EventRepository#deleteProfilelessOf}), so
     * nothing of its sessions stays behind. {@code unknown} deletes every event without a profile, also those of
     * sessions that later knew their profile. The player row stays (it is the login record). The co-op share grants the
     * player gave are deleted too (all, or that profile's); grants other members gave the player are theirs and stay.
     */
    @DeleteMapping(ApiPaths.ME_DATA)
    @Transactional
    public DeleteResult deleteMyData(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile) {
        ProfileFilter filter = QueryParser.profile(profile);
        int deleted = 0;
        if (filter instanceof ProfileFilter.Id id) {
            // Before the profile's own events are gone: they tell which events without a profile belong to it.
            deleted += events.deleteProfilelessOf(player.uuid(), id.profileId());
        }
        deleted += events.delete(new EventScope(List.of(player.uuid()), filter, null, null, List.of()));
        switch (filter) {
            case ProfileFilter.Any any -> {
                profiles.deleteAll(player.uuid());
                shares.deleteOwned(player.uuid());
            }
            case ProfileFilter.Id id -> {
                profiles.delete(player.uuid(), id.profileId());
                shares.deleteOwned(player.uuid(), id.profileId());
            }
            case ProfileFilter.Unknown unknown -> {
            }
        }
        return new DeleteResult((long) deleted);
    }
}
