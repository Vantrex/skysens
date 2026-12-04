package de.vantrex.skysens.backend.player.application.port.in;

import java.time.Instant;
import java.util.UUID;

/** Keeps the {@code player} row of a logged-in player: every login, ingest and write that references it. */
public interface RecordPlayerUseCase {

    /**
     * Inserts the player, or updates its name and last-seen time. Safe inside a caller's transaction and against
     * concurrent calls for the same player.
     */
    void recordSeen(UUID player, String name, Instant at);
}
