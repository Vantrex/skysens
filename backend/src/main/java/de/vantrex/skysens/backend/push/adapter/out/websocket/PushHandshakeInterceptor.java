package de.vantrex.skysens.backend.push.adapter.out.websocket;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

/**
 * Takes the caller from the handshake request into the session. The bearer token filter already refused the
 * handshake (401) without a valid token; this only copies its result ({@code AuthenticatedPlayer} request attribute).
 */
class PushHandshakeInterceptor implements HandshakeInterceptor {

    static final String PLAYER = "player";
    /** The request attribute the bearer token filter stores the caller under. */
    private static final String REQUEST_ATTRIBUTE = AuthenticatedPlayer.class.getName();

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
            Map<String, Object> attributes) {
        if (request instanceof ServletServerHttpRequest servlet
                && servlet.getServletRequest().getAttribute(REQUEST_ATTRIBUTE) instanceof AuthenticatedPlayer player) {
            attributes.put(PLAYER, player);
            return true;
        }
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        return false;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
            Exception exception) {
    }
}
