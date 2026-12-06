package de.vantrex.skysens.shared.bi.api;

/**
 * A member's totals in a co-op {@code GET /networth/latest} ({@code member=ALL}).
 *
 * @param member UUID of the player
 * @param name   player name, or {@code null}
 * @param totals the member's totals over all categories
 */
public record NetworthMemberDto(String member, String name, NetworthValues totals) {
}
