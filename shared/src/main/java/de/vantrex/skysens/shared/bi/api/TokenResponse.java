package de.vantrex.skysens.shared.bi.api;

/**
 * Answer to a successful login ({@code /auth/verify} or {@code /auth/dev}).
 *
 * @param token      backend token, sent as {@code Authorization: Bearer <token>}; keep it in memory only
 * @param expiresAt  epoch millis when the token expires
 * @param playerUuid the player's UUID (with dashes)
 * @param playerName the player's current name
 */
public record TokenResponse(String token, Long expiresAt, String playerUuid, String playerName) {
}
