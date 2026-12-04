package de.vantrex.skysens.shared.bi.api;

/**
 * Answer of {@code GET /me}: who the token belongs to and what the account may do. New fields may be added; clients
 * ignore what they don't know.
 *
 * @param playerUuid the player's UUID (with dashes)
 * @param playerName the player's name at login
 * @param premium    whether the player is a premium SkySens player (may share their player scale)
 */
public record AccountDto(String playerUuid, String playerName, boolean premium) {
}
