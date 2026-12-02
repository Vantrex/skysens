package de.vantrex.skysens.backend.coop;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The {@code coop_share} table: share grants from a data owner to co-op members, per profile. Plain SQL that runs on
 * H2 (PostgreSQL mode) and PostgreSQL.
 */
@Repository
public class CoopShareRepository {

    private final JdbcClient jdbc;

    public CoopShareRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A member in a grant, with the name known for them. */
    public record Member(UUID uuid, String name) {
    }

    /**
     * Replaces the owner's grant for the profile with {@code members} (empty = no grant). Call inside a transaction so
     * readers never see the profile half-granted.
     */
    public void replace(UUID profileId, UUID owner, Collection<Member> members, Instant at) {
        deleteOwned(owner, profileId);
        OffsetDateTime grantedAt = OffsetDateTime.ofInstant(at, ZoneOffset.UTC);
        for (Member member : members) {
            jdbc.sql("INSERT INTO coop_share (profile_id, owner_uuid, member_uuid, member_name, granted_at) "
                            + "VALUES (:profile, :owner, :member, :name, :at)")
                    .param("profile", profileId)
                    .param("owner", owner)
                    .param("member", member.uuid())
                    .param("name", member.name())
                    .param("at", grantedAt)
                    .update();
        }
    }

    /** Whom the owner shares the profile with, by name. */
    public List<Member> grantedBy(UUID owner, UUID profileId) {
        return jdbc.sql("SELECT member_uuid, member_name FROM coop_share WHERE owner_uuid = :owner "
                        + "AND profile_id = :profile ORDER BY LOWER(member_name), member_uuid")
                .param("owner", owner)
                .param("profile", profileId)
                .query((rs, n) -> new Member(rs.getObject("member_uuid", UUID.class), rs.getString("member_name")))
                .list();
    }

    /** The owners who share the profile with {@code member}, with their name of their last login, by name. */
    public List<Member> sharedWith(UUID member, UUID profileId) {
        return jdbc.sql("SELECT s.owner_uuid, p.name FROM coop_share s JOIN player p ON p.player_uuid = s.owner_uuid "
                        + "WHERE s.member_uuid = :member AND s.profile_id = :profile "
                        + "ORDER BY LOWER(p.name), s.owner_uuid")
                .param("member", member)
                .param("profile", profileId)
                .query((rs, n) -> new Member(rs.getObject("owner_uuid", UUID.class), rs.getString("name")))
                .list();
    }

    /** The profiles on which the player shares with someone or someone shares with the player. */
    public Set<UUID> profilesWithGrants(UUID player) {
        return jdbc.sql("SELECT DISTINCT profile_id FROM coop_share WHERE owner_uuid = :player OR member_uuid = :player")
                .param("player", player)
                .query((rs, n) -> rs.getObject("profile_id", UUID.class))
                .list().stream().collect(Collectors.toSet());
    }

    /** Deletes all grants the owner gave. */
    public int deleteOwned(UUID owner) {
        return jdbc.sql("DELETE FROM coop_share WHERE owner_uuid = :owner").param("owner", owner).update();
    }

    /** Deletes the grants the owner gave for one profile. */
    public int deleteOwned(UUID owner, UUID profileId) {
        return jdbc.sql("DELETE FROM coop_share WHERE owner_uuid = :owner AND profile_id = :profile")
                .param("owner", owner)
                .param("profile", profileId)
                .update();
    }
}
