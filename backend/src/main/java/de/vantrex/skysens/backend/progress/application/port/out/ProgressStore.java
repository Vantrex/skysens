package de.vantrex.skysens.backend.progress.application.port.out;

import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.backend.progress.domain.StoredProgress;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The {@code skyblock_progress} table: the latest Hypixel fetch per player (no history). */
public interface ProgressStore {

    /** The player's latest fetch, and marks it as read at {@code now} (for the retention). */
    Optional<StoredProgress> read(UUID player, Instant now);

    /** Replaces the player's fetch (atomic upsert). */
    void save(UUID player, List<SkyblockProfile> profiles, Instant fetchedAt);

    void delete(UUID player);

    /** Deletes fetches not read since {@code before}; returns how many. */
    int deleteUnreadBefore(Instant before);
}
