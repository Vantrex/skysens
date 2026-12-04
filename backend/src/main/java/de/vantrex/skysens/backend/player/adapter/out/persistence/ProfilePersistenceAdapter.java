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

/** The {@code profile} table. */
@Repository
class ProfilePersistenceAdapter implements ProfileRepository {

    private final JdbcClient jdbc;

    ProfilePersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Insert-if-absent with {@code ON CONFLICT DO NOTHING}, then widen with {@code LEAST}/{@code GREATEST}. The name is
     * written before {@code last_seen} is widened, so a late upload of an old name is compared with the newer events.
     */
    @Override
    public void touch(UUID player, UUID profileId, Instant earliest, Instant latest, String name, Instant nameAt) {
        OffsetDateTime first = OffsetDateTime.ofInstant(earliest, ZoneOffset.UTC);
        OffsetDateTime last = OffsetDateTime.ofInstant(latest, ZoneOffset.UTC);
        if (name != null) {
            jdbc.sql("UPDATE profile SET name = :name WHERE player_uuid = :player AND profile_id = :profile "
                            + "AND (name IS NULL OR last_seen <= :at)")
                    .param("name", name)
                    .param("player", player)
                    .param("profile", profileId)
                    .param("at", OffsetDateTime.ofInstant(nameAt, ZoneOffset.UTC))
                    .update();
        }
        jdbc.sql("INSERT INTO profile (player_uuid, profile_id, name, first_seen, last_seen) "
                        + "VALUES (:player, :profile, :name, :first, :last) ON CONFLICT DO NOTHING")
                .param("name", name)
                .param("player", player)
                .param("profile", profileId)
                .param("first", first)
                .param("last", last)
                .update();
        jdbc.sql("UPDATE profile SET first_seen = LEAST(first_seen, :first), last_seen = GREATEST(last_seen, :last) "
                        + "WHERE player_uuid = :player AND profile_id = :profile")
                .param("player", player)
                .param("profile", profileId)
                .param("first", first)
                .param("last", last)
                .update();
    }

    @Override
    public List<Profile> list(UUID player) {
        return jdbc.sql("SELECT profile_id, name, first_seen, last_seen FROM profile WHERE player_uuid = :player "
                        + "ORDER BY last_seen DESC, profile_id")
                .param("player", player)
                .query((rs, n) -> new Profile(
                        rs.getObject("profile_id", UUID.class),
                        rs.getString("name"),
                        rs.getObject("first_seen", OffsetDateTime.class).toInstant(),
                        rs.getObject("last_seen", OffsetDateTime.class).toInstant()))
                .list();
    }

    @Override
    public int deleteAll(UUID player) {
        return jdbc.sql("DELETE FROM profile WHERE player_uuid = :player").param("player", player).update();
    }

    @Override
    public int delete(UUID player, UUID profileId) {
        return jdbc.sql("DELETE FROM profile WHERE player_uuid = :player AND profile_id = :profile")
                .param("player", player)
                .param("profile", profileId)
                .update();
    }
}
