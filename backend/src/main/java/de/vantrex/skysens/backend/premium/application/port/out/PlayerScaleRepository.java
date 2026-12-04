package de.vantrex.skysens.backend.premium.application.port.out;

import de.vantrex.skysens.backend.premium.domain.SharedScale;
import de.vantrex.skysens.shared.bi.api.PlayerShape;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The {@code shared_player_scale} table. */
public interface PlayerScaleRepository {

    /**
     * Sets the player's shared shape (atomic upsert of all axes and the uniform scale). The player must exist in
     * {@code player}.
     */
    void put(UUID player, PlayerShape shape, Instant at);

    /** Stops sharing; returns whether a scale was shared. */
    boolean delete(UUID player);

    /** The shared scales of players who are premium now, sorted by player UUID. */
    List<SharedScale> premiumScales();
}
