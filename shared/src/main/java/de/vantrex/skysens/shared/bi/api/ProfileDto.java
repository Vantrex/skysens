package de.vantrex.skysens.shared.bi.api;

/**
 * A SkyBlock profile the player has events for ({@code GET /profiles}). Events without a profile are not listed; they
 * are queried with {@link QueryParams#PROFILE_UNKNOWN}.
 *
 * @param profileId profile UUID
 * @param name      profile name ({@code "Lemon"}), or {@code null} while unknown
 * @param firstSeen epoch millis of the earliest event of the profile
 * @param lastSeen  epoch millis of the latest event of the profile
 * @param coop      whether co-op members share data on this profile (always {@code false} until co-op sharing)
 */
public record ProfileDto(String profileId, String name, Long firstSeen, Long lastSeen, Boolean coop) {
}
