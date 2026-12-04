package de.vantrex.skysens.backend.auth.application.port.in;

import de.vantrex.skysens.shared.bi.api.ChallengeResponse;
import de.vantrex.skysens.shared.bi.api.TokenResponse;

/**
 * The login flow of {@code docs/architecture/bi.md#auth}: challenge, Mojang {@code hasJoined} check, token.
 * {@code clientIp} is the TCP peer, used for the per-IP rate limits.
 */
public interface LoginUseCase {

    /** Step 1: a single-use challenge bound to {@code username}. */
    ChallengeResponse challenge(String username, String clientIp);

    /**
     * Step 2, after the client called {@code joinServer} with {@code JoinHash.of(origin, nonce)}: asks Mojang whether
     * the challenge's username joined with that serverId. The challenge is consumed by this call either way.
     */
    TokenResponse verify(String challengeId, String clientIp);

    /** Dev client login for an offline account: a token for the offline UUID of {@code username}. */
    TokenResponse devLogin(String username, String clientIp);
}
