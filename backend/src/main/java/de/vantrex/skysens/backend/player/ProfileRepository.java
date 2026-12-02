package de.vantrex.skysens.backend.player;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The {@code profile} table: the SkyBlock profiles a player has events for, maintained on ingest. Plain SQL that runs
 * on H2 (PostgreSQL mode) and PostgreSQL.
 */
@Repository
public class ProfileRepository {

    private final JdbcClient jdbc;

    public ProfileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A stored profile. {@code name} is {@code null} until an event names it. */
    public record Profile(UUID profileId, String name, Instant firstSeen, Instant lastSeen) {
    }

    /**
     * Records that the player has events of the profile between {@code earliest} and {@code latest}: inserts the row
     * or widens its {@code first_seen}/{@code last_seen}. Portable without a vendor upsert: insert-if-absent with
     * {@code ON CONFLICT DO NOTHING} (no conflict target, see
     * {@link de.vantrex.skysens.backend.event.EventRepository}), then update with {@code LEAST}/{@code GREATEST}.
     */
    public void touch(UUID player, UUID profileId, Instant earliest, Instant latest) {
        touch(player, profileId, earliest, latest, null, null);
    }

    /**
     * Like {@link #touch(UUID, UUID, Instant, Instant)}, and stores {@code name} (from a {@code session.start} at
     * {@code nameAt}) unless the profile already has a name and events newer than {@code nameAt}: the newest name wins,
     * also when an older queue segment is uploaded late. {@code name} {@code null} leaves the name as it is.
     */
    public void touch(UUID player, UUID profileId, Instant earliest, Instant latest, String name, Instant nameAt) {
        OffsetDateTime first = OffsetDateTime.ofInstant(earliest, ZoneOffset.UTC);
        OffsetDateTime last = OffsetDateTime.ofInstant(latest, ZoneOffset.UTC);
        if (name != null) {
            // Before widening last_seen, so a late upload of an old name is compared with the newer events.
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

    /** The player's profiles, most recently seen first. */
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

    /** Deletes all of the player's profiles. */
    public int deleteAll(UUID player) {
        return jdbc.sql("DELETE FROM profile WHERE player_uuid = :player").param("player", player).update();
    }

    /** Deletes one of the player's profiles. */
    public int delete(UUID player, UUID profileId) {
        return jdbc.sql("DELETE FROM profile WHERE player_uuid = :player AND profile_id = :profile")
                .param("player", player)
                .param("profile", profileId)
                .update();
    }
}
