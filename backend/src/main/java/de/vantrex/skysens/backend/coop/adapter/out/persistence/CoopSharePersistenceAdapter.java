package de.vantrex.skysens.backend.coop.adapter.out.persistence;

import de.vantrex.skysens.backend.coop.application.port.out.CoopShareRepository;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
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

/** The {@code coop_share} table. */
@Repository
class CoopSharePersistenceAdapter implements CoopShareRepository {

    private final JdbcClient jdbc;

    CoopSharePersistenceAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void replace(UUID profileId, UUID owner, Collection<CoopMember> members, Instant at) {
        deleteOwned(owner, profileId);
        OffsetDateTime grantedAt = OffsetDateTime.ofInstant(at, ZoneOffset.UTC);
        for (CoopMember member : members) {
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

    @Override
    public List<CoopMember> grantedBy(UUID owner, UUID profileId) {
        return jdbc.sql("SELECT member_uuid, member_name FROM coop_share WHERE owner_uuid = :owner "
                        + "AND profile_id = :profile ORDER BY LOWER(member_name), member_uuid")
                .param("owner", owner)
                .param("profile", profileId)
                .query((rs, n) -> new CoopMember(rs.getObject("member_uuid", UUID.class), rs.getString("member_name")))
                .list();
    }

    @Override
    public List<UUID> ownersSharingWith(UUID member, UUID profileId) {
        return jdbc.sql("SELECT owner_uuid FROM coop_share WHERE member_uuid = :member AND profile_id = :profile "
                        + "ORDER BY owner_uuid")
                .param("member", member)
                .param("profile", profileId)
                .query((rs, n) -> rs.getObject("owner_uuid", UUID.class))
                .list();
    }

    @Override
    public Set<UUID> profilesWithGrants(UUID player) {
        return jdbc.sql("SELECT DISTINCT profile_id FROM coop_share WHERE owner_uuid = :player OR member_uuid = :player")
                .param("player", player)
                .query((rs, n) -> rs.getObject("profile_id", UUID.class))
                .list().stream().collect(Collectors.toSet());
    }

    @Override
    public int deleteOwned(UUID owner) {
        return jdbc.sql("DELETE FROM coop_share WHERE owner_uuid = :owner").param("owner", owner).update();
    }

    @Override
    public int deleteOwned(UUID owner, UUID profileId) {
        return jdbc.sql("DELETE FROM coop_share WHERE owner_uuid = :owner AND profile_id = :profile")
                .param("owner", owner)
                .param("profile", profileId)
                .update();
    }
}
