package de.vantrex.skysens.backend.premium.domain;

import de.vantrex.skysens.shared.bi.api.PlayerShape;
import java.util.UUID;

/** The player shape a player shares (per axis since T058; a uniform share has the same value on every axis). */
public record SharedScale(UUID player, PlayerShape shape) {
}
