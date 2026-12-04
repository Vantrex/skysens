package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import de.vantrex.skysens.backend.progress.application.port.out.ProgressStore;
import de.vantrex.skysens.backend.progress.domain.CachedProfile;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.backend.progress.domain.StoredProgress;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The {@code skyblock_progress} and {@code skyblock_profile_cache} tables: reads, touches and deletes through JPA, the
 * upserts and the delete by member as native SQL.
 */
@Repository
class ProgressPersistenceAdapter implements ProgressStore {

    private static final Logger LOG = LoggerFactory.getLogger(ProgressPersistenceAdapter.class);

    private final SkyblockProgressJpaRepository rows;
    private final ProfileCacheJpaRepository profiles;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    ProgressPersistenceAdapter(SkyblockProgressJpaRepository rows, ProfileCacheJpaRepository profiles, JdbcClient jdbc,
            JsonMapper json) {
        this.rows = rows;
        this.profiles = profiles;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<StoredProgress> read(UUID player, Instant now) {
        Optional<SkyblockProgressEntity> row = rows.findById(player);
        if (row.isEmpty()) {
            return Optional.empty();
        }
        rows.touch(player, now);
        try {
            ProgressJson stored = json.readValue(row.get().data(), ProgressJson.class);
            if (stored == null || stored.v() != ProgressJson.VERSION || stored.profiles() == null) {
                return Optional.empty();
            }
            return Optional.of(new StoredProgress(stored.profiles(), row.get().fetchedAt()));
        } catch (JacksonException e) {
            LOG.warn("Unreadable skyblock_progress row, fetched again: {}", e.getOriginalMessage());
            return Optional.empty();
        }
    }

    /** Native: atomic upserts, safe against a concurrent delete or a second fetch; both tables in one transaction. */
    @Override
    @Transactional
    public void save(UUID player, List<SkyblockProfile> fetched, Instant fetchedAt) {
        OffsetDateTime at = OffsetDateTime.ofInstant(fetchedAt, ZoneOffset.UTC);
        jdbc.sql("INSERT INTO skyblock_progress (player_uuid, fetched_at, last_read_at, data) "
                        + "VALUES (:uuid, :at, :at, CAST(:data AS jsonb)) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET fetched_at = EXCLUDED.fetched_at, "
                        + "last_read_at = EXCLUDED.last_read_at, data = EXCLUDED.data")
                .param("uuid", player)
                .param("at", at)
                .param("data", json.writeValueAsString(new ProgressJson(ProgressJson.VERSION, fetched)))
                .update();
        for (SkyblockProfile profile : fetched) {
            jdbc.sql("INSERT INTO skyblock_profile_cache (profile_id, fetched_at, data) "
                            + "VALUES (:id, :at, CAST(:data AS jsonb)) "
                            + "ON CONFLICT (profile_id) DO UPDATE SET fetched_at = EXCLUDED.fetched_at, "
                            + "data = EXCLUDED.data WHERE skyblock_profile_cache.fetched_at <= EXCLUDED.fetched_at")
                    .param("id", profile.profileId())
                    .param("at", at)
                    .param("data", json.writeValueAsString(new ProfileCacheJson(ProfileCacheJson.VERSION, profile)))
                    .update();
        }
    }

    @Override
    public Optional<CachedProfile> cachedProfile(UUID profileId) {
        return profiles.findById(profileId).flatMap(row -> {
            try {
                ProfileCacheJson stored = json.readValue(row.data(), ProfileCacheJson.class);
                if (stored == null || stored.v() != ProfileCacheJson.VERSION || stored.profile() == null) {
                    return Optional.empty();
                }
                return Optional.of(new CachedProfile(stored.profile(), row.fetchedAt()));
            } catch (JacksonException e) {
                return Optional.empty();
            }
        });
    }

    /** Native for the cache: JSONB containment finds the profiles that list the player as a member. */
    @Override
    @Transactional
    public void delete(UUID player) {
        rows.deleteByPlayer(player);
        jdbc.sql("DELETE FROM skyblock_profile_cache WHERE data -> 'profile' -> 'members' @> CAST(:member AS jsonb)")
                .param("member", "[{\"uuid\":\"" + player + "\"}]")
                .update();
    }

    @Override
    public int deleteUnreadBefore(Instant before) {
        return rows.deleteUnreadBefore(before);
    }

    @Override
    public int deleteProfilesFetchedBefore(Instant before) {
        return profiles.deleteFetchedBefore(before);
    }
}
