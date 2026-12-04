package de.vantrex.skysens.backend.progress.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The latest Hypixel fetch of one player: every SkyBlock profile they are a member of. One per player, overwritten by
 * each fetch (no history).
 *
 * @param profiles  the player's profiles (empty: Hypixel knows no SkyBlock profile of the player)
 * @param fetchedAt when Hypixel answered
 */
public record StoredProgress(List<SkyblockProfile> profiles, Instant fetchedAt) {

    public StoredProgress {
        profiles = List.copyOf(profiles);
    }

    /**
     * Whether this fetch is a negative result: Hypixel knows no profile of the player, or the player's Collections API
     * setting is off on their selected profile. Decided by the stored data alone, never by what a request asks for, so
     * no request can shorten the refresh interval (asking for an unknown profile id is a 404 until the next refresh).
     */
    public boolean negativeFor(UUID player) {
        return profile(null).map(p -> p.negativeFor(player)).orElse(true);
    }

    /** {@code profileId}'s profile, or, for {@code null}, the selected one (else the first). */
    public Optional<SkyblockProfile> profile(UUID profileId) {
        if (profileId != null) {
            return profiles.stream().filter(p -> p.profileId().equals(profileId)).findFirst();
        }
        return profiles.stream().filter(SkyblockProfile::selected).findFirst()
                .or(() -> profiles.stream().findFirst());
    }
}
