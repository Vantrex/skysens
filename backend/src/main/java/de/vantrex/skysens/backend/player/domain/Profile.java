package de.vantrex.skysens.backend.player.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A SkyBlock profile a player has events for, maintained on ingest. {@code name} is {@code null} until a
 * {@code session.start} names it.
 */
public record Profile(UUID profileId, String name, Instant firstSeen, Instant lastSeen) {
}
