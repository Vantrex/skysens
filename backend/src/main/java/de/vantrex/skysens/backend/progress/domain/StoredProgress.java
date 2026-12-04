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

    /** {@code profileId}'s profile, or, for {@code null}, the selected one (else the first). */
    public Optional<SkyblockProfile> profile(UUID profileId) {
        if (profileId != null) {
            return profiles.stream().filter(p -> p.profileId().equals(profileId)).findFirst();
        }
        return profiles.stream().filter(SkyblockProfile::selected).findFirst()
                .or(() -> profiles.stream().findFirst());
    }
}
