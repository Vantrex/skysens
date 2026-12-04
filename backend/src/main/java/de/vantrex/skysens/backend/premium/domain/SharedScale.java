package de.vantrex.skysens.backend.premium.domain;

import java.util.UUID;

/** The player scale a player shares. */
public record SharedScale(UUID player, float scale) {
}
