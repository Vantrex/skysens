package de.vantrex.skysens.shared.bi.api;

/**
 * Answer to {@code POST /api/v1/auth/challenge}.
 *
 * @param challengeId id to send to {@code /auth/verify}
 * @param nonce       random value; the client derives the {@code serverId} with
 *                    {@link de.vantrex.skysens.shared.bi.auth.JoinHash#of(String, String)}, never uses it directly
 * @param expiresAt   epoch millis after which the challenge can no longer be verified
 */
public record ChallengeResponse(String challengeId, String nonce, Long expiresAt) {
}
