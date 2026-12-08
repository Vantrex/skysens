package de.vantrex.skysens.backend.auth.adapter.in.web;

import de.vantrex.skysens.backend.auth.application.port.in.AuthenticateUseCase;
import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Requires a valid backend token ({@code Authorization: Bearer <token>}) on every {@code /api/v1/**} request except
 * the auth endpoints and the public reads (listed one by one, see {@link ApiPaths#PUBLIC}), and stores the caller as
 * {@link AuthenticatedPlayer} request attribute ({@link #REQUEST_ATTRIBUTE}). {@code /auth/refresh} is not public:
 * renewing needs a valid token. Registered for {@code /api/v1/*} in
 * {@link AuthWebConfig}. The header value is never logged.
 */
public class BearerTokenFilter extends OncePerRequestFilter {

    /** Request attribute under which the caller is stored. */
    static final String REQUEST_ATTRIBUTE = AuthenticatedPlayer.class.getName();

    private static final String BEARER_PREFIX = "Bearer ";
    private static final Set<String> PUBLIC_PATHS =
            Set.of(ApiPaths.AUTH_CHALLENGE, ApiPaths.AUTH_VERIFY, ApiPaths.AUTH_DEV, ApiPaths.PUBLIC_PLAYER_SCALES,
                    ApiPaths.PUBLIC_PATCH_NOTES);
    private static final String UNAUTHORIZED_BODY = "{\"code\":\"" + ApiErrorCodes.UNAUTHORIZED
            + "\",\"message\":\"Missing, invalid or expired token\"}";

    private final AuthenticateUseCase authentication;

    BearerTokenFilter(AuthenticateUseCase authentication) {
        this.authentication = authentication;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Servlet path: decoded, normalised and without path parameters (";..."), so it can't be dressed up.
        return PUBLIC_PATHS.contains(path(request));
    }

    private static String path(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        String pathInfo = request.getPathInfo();
        return pathInfo == null ? servletPath : servletPath + pathInfo;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<AuthenticatedPlayer> player = bearerToken(request).flatMap(authentication::authenticate);
        if (player.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(UNAUTHORIZED_BODY);
            return;
        }
        request.setAttribute(REQUEST_ATTRIBUTE, player.get());
        chain.doFilter(request, response);
    }

    /** The token of the {@code Authorization: Bearer} header, if there is one. */
    static Optional<String> bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || header.length() <= BEARER_PREFIX.length()
                || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return Optional.empty();
        }
        return Optional.of(header.substring(BEARER_PREFIX.length()).trim());
    }
}
