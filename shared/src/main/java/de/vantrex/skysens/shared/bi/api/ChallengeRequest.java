package de.vantrex.skysens.shared.bi.api;

/**
 * Body of {@code POST /api/v1/auth/challenge}, also used for {@code POST /api/v1/auth/dev}.
 *
 * @param username the Minecraft username the challenge is bound to
 */
public record ChallengeRequest(String username) {
}
