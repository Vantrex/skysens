package de.vantrex.skysens.backend.progress.application.port.out;

import de.vantrex.skysens.backend.progress.domain.CachedProfile;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.backend.progress.domain.StoredProgress;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The {@code skyblock_progress} table (the latest Hypixel fetch per player, no history) and
 * {@code skyblock_profile_cache} (the latest fetch per profile, for co-op members).
 */
public interface ProgressStore {

    /** The player's latest fetch, and marks it as read at {@code now} (for the retention). */
    Optional<StoredProgress> read(UUID player, Instant now);

    /** Replaces the player's fetch and the cached copy of each of its profiles (atomic upserts, one transaction). */
    void save(UUID player, List<SkyblockProfile> profiles, Instant fetchedAt);

    /** The latest fetch of {@code profileId} by any of its members. */
    Optional<CachedProfile> cachedProfile(UUID profileId);

    /** Deletes the player's fetch and every cached profile the player is a member of. */
    void delete(UUID player);

    /** Deletes fetches not read since {@code before}; returns how many. */
    int deleteUnreadBefore(Instant before);

    /** Deletes cached profiles fetched before {@code before} (they are only reused within the refresh interval). */
    int deleteProfilesFetchedBefore(Instant before);
}
