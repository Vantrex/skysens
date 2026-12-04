package de.vantrex.skysens.backend.auth.adapter.in.web;

import de.vantrex.skysens.backend.auth.application.port.in.LoginUseCase;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.ChallengeRequest;
import de.vantrex.skysens.shared.bi.api.TokenResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/auth/dev}: login without Mojang for the dev client's offline account. Two locks: the bean
 * only exists with {@code skysens.auth.dev-login=true} (set only in {@code application-local.yml}; otherwise the path
 * is a 404), and it only answers requests whose TCP peer is a loopback address. Forwarded headers are ignored.
 */
@RestController
@ConditionalOnProperty(name = "skysens.auth.dev-login", havingValue = "true")
public class DevLoginController {

    private final LoginUseCase auth;

    DevLoginController(LoginUseCase auth) {
        this.auth = auth;
    }

    @PostMapping(ApiPaths.AUTH_DEV)
    public TokenResponse devLogin(@RequestBody ChallengeRequest body, HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (!isLoopback(remote)) {
            throw new ApiException(ApiException.Status.FORBIDDEN, ApiErrorCodes.FORBIDDEN,
                    "Dev login is only allowed from localhost");
        }
        return auth.devLogin(body.username(), remote);
    }

    static boolean isLoopback(String address) {
        if (address == null || address.isEmpty()) {
            return false;
        }
        // getRemoteAddr() is an IP literal, so this does no DNS lookup. Covers 127.0.0.0/8, ::1 and ::ffff:127.x.
        try {
            return InetAddress.ofLiteral(address).isLoopbackAddress();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
