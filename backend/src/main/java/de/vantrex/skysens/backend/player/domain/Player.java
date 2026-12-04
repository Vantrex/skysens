package de.vantrex.skysens.backend.player.domain;

import java.time.Instant;
import java.util.UUID;

/** A player who logged in at least once: the login record, with the name of the last login. */
public record Player(UUID uuid, String name, Instant firstSeen, Instant lastSeen) {
}
