package de.vantrex.skysens.shared.bi.api;

/**
 * Body of {@code POST /api/v1/auth/verify}, sent after the client called Mojang's {@code joinServer}.
 *
 * @param challengeId the id from {@link ChallengeResponse}
 */
public record VerifyRequest(String challengeId) {
}
