package de.vantrex.skysens.backend.push.adapter.out.websocket;

import de.vantrex.skysens.shared.bi.api.ApiPaths;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Registers the push channel at {@code ApiPaths.PUSH}. No allowed origins are set: the mod's client sends no
 * {@code Origin}, and browsers (which do) are refused by Spring's same-origin default.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
class PushWebSocketConfig implements WebSocketConfigurer {

    private final WebSocketPushChannel channel;

    PushWebSocketConfig(WebSocketPushChannel channel) {
        this.channel = channel;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(channel, ApiPaths.PUSH).addInterceptors(new PushHandshakeInterceptor());
    }
}
