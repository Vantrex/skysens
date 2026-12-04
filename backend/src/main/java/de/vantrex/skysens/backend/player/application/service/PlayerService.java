package de.vantrex.skysens.backend.player.application.service;

import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.player.application.port.in.RecordPlayerUseCase;
import de.vantrex.skysens.backend.player.application.port.out.PlayerRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The login record of players. */
@Service
public class PlayerService implements RecordPlayerUseCase, PlayerNamesQuery {

    private final PlayerRepository players;

    PlayerService(PlayerRepository players) {
        this.players = players;
    }

    @Override
    public void recordSeen(UUID player, String name, Instant at) {
        players.upsert(player, name, at);
    }

    @Override
    public Map<UUID, String> names(Collection<UUID> uuids) {
        return uuids.isEmpty() ? Map.of() : players.names(uuids);
    }
}
