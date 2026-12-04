package de.vantrex.skysens.backend.player.adapter.out.persistence;

import de.vantrex.skysens.backend.player.application.port.out.ProfileRepository;
import de.vantrex.skysens.backend.player.domain.Profile;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code profile} table: reads and deletes through JPA, the upsert as native SQL. */
@Repository
class ProfilePersistenceAdapter implements ProfileRepository {

    private final ProfileJpaRepository profiles;
    private final JdbcClient jdbc;

    ProfilePersistenceAdapter(ProfileJpaRepository profiles, JdbcClient jdbc) {
        this.profiles = profiles;
        this.jdbc = jdbc;
    }

    /**
     * One atomic upsert. All {@code SET} expressions see the row as it was, so the name is compared with the
     * {@code last_seen} before this upload widened it: a late upload of an old name loses against newer events. The
     * casts type the parameters that may be {@code null}.
     */
    @Override
    public void touch(UUID player, UUID profileId, Instant earliest, Instant latest, String name, Instant nameAt) {
        jdbc.sql("INSERT INTO profile AS p (player_uuid, profile_id, name, first_seen, last_seen) "
                        + "VALUES (:player, :profile, CAST(:name AS VARCHAR(32)), :first, :last) "
                        + "ON CONFLICT (player_uuid, profile_id) DO UPDATE SET "
                        + "name = CASE WHEN EXCLUDED.name IS NOT NULL "
                        + "AND (p.name IS NULL OR p.last_seen <= CAST(:at AS TIMESTAMP WITH TIME ZONE)) "
                        + "THEN EXCLUDED.name ELSE p.name END, "
                        + "first_seen = LEAST(p.first_seen, EXCLUDED.first_seen), "
                        + "last_seen = GREATEST(p.last_seen, EXCLUDED.last_seen)")
                .param("player", player)
                .param("profile", profileId)
                .param("name", name)
                .param("first", utc(earliest))
                .param("last", utc(latest))
                .param("at", nameAt == null ? null : utc(nameAt))
                .update();
    }

    @Override
    public List<Profile> list(UUID player) {
        return profiles.findByPlayer(player).stream()
                .map(p -> new Profile(p.id().profileId(), p.name(), p.firstSeen(), p.lastSeen()))
                .toList();
    }

    @Override
    public int deleteAll(UUID player) {
        return profiles.deleteByPlayer(player);
    }

    @Override
    public int delete(UUID player, UUID profileId) {
        return profiles.deleteByPlayerAndProfile(player, profileId);
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
