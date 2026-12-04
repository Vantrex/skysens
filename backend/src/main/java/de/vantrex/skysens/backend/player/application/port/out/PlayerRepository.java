package de.vantrex.skysens.backend.player.application.port.out;

import de.vantrex.skysens.backend.player.domain.Player;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The {@code player} table. */
public interface PlayerRepository {

    /** Inserts the player, or updates its name and {@code last_seen}; atomic, also under concurrent calls. */
    void upsert(UUID uuid, String name, Instant seenAt);

    Optional<Player> find(UUID uuid);

    /** Names of the given players that exist. */
    Map<UUID, String> names(Collection<UUID> uuids);
}
