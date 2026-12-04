package de.vantrex.skysens.backend.auth.application.port.in;

import de.vantrex.skysens.shared.bi.api.TokenResponse;

/**
 * {@code POST /auth/refresh}: a fresh token for the player of a still valid token, without Mojang, as long as the
 * login session is younger than {@code skysens.auth.session-max-age}. Only the backend's own token is involved.
 */
public interface RenewTokenUseCase {

    /**
     * @param token    the caller's current bearer token (already checked by the bearer filter, checked again here)
     * @param clientIp the TCP peer, for the per-IP rate limit
     */
    TokenResponse renew(String token, String clientIp);
}
