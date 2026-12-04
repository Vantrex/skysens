package de.vantrex.skysens.backend.auth.adapter.in.web;

import de.vantrex.skysens.backend.auth.application.port.in.LoginUseCase;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.ChallengeRequest;
import de.vantrex.skysens.shared.bi.api.ChallengeResponse;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import de.vantrex.skysens.shared.bi.api.VerifyRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/auth/challenge} and {@code /auth/verify}. The client IP for rate limits is the TCP peer
 * ({@code getRemoteAddr()}); forwarded headers are never trusted.
 */
@RestController
public class AuthController {

    private final LoginUseCase auth;

    AuthController(LoginUseCase auth) {
        this.auth = auth;
    }

    @PostMapping(ApiPaths.AUTH_CHALLENGE)
    public ChallengeResponse challenge(@RequestBody ChallengeRequest body, HttpServletRequest request) {
        return auth.challenge(body.username(), request.getRemoteAddr());
    }

    @PostMapping(ApiPaths.AUTH_VERIFY)
    public TokenResponse verify(@RequestBody VerifyRequest body, HttpServletRequest request) {
        return auth.verify(body.challengeId(), request.getRemoteAddr());
    }
}
