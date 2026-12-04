package de.vantrex.skysens.backend.player.adapter.out.persistence;

import de.vantrex.skysens.backend.player.application.port.out.PlayerRepository;
import de.vantrex.skysens.backend.player.domain.Player;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The {@code player} table: reads through JPA, the upsert as native SQL. */
@Repository
class PlayerPersistenceAdapter implements PlayerRepository {

    private final PlayerJpaRepository players;
    private final JdbcClient jdbc;

    PlayerPersistenceAdapter(PlayerJpaRepository players, JdbcClient jdbc) {
        this.players = players;
        this.jdbc = jdbc;
    }

    /**
     * Native because JPA has no atomic insert-or-update: {@code ON CONFLICT DO UPDATE} absorbs a concurrent first login
     * of the same player instead of failing, which on PostgreSQL would abort the caller's whole transaction (a JPA
     * {@code save} also would overwrite {@code first_seen}).
     */
    @Override
    public void upsert(UUID uuid, String name, Instant seenAt) {
        jdbc.sql("INSERT INTO player (player_uuid, name, first_seen, last_seen) VALUES (:uuid, :name, :seen, :seen) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET name = EXCLUDED.name, last_seen = EXCLUDED.last_seen")
                .param("uuid", uuid)
                .param("name", name)
                .param("seen", OffsetDateTime.ofInstant(seenAt, ZoneOffset.UTC))
                .update();
    }

    @Override
    public Optional<Player> find(UUID uuid) {
        return players.findById(uuid).map(p -> new Player(p.uuid(), p.name(), p.firstSeen(), p.lastSeen()));
    }

    @Override
    public Map<UUID, String> names(Collection<UUID> uuids) {
        Map<UUID, String> names = new HashMap<>();
        for (Object[] row : players.findNames(uuids)) {
            names.put((UUID) row[0], (String) row[1]);
        }
        return names;
    }
}
