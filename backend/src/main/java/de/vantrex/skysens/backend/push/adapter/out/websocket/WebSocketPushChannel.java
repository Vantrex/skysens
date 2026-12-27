package de.vantrex.skysens.backend.push.adapter.out.websocket;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.push.application.port.out.PushChannel;
import de.vantrex.skysens.backend.push.application.service.PushProperties;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.json.JsonMapper;

/**
 * The WebSocket end of the push channel ({@code ApiPaths.PUSH}). The handshake went through the bearer token filter,
 * so every session has its {@link AuthenticatedPlayer} ({@link PushHandshakeInterceptor}). Sessions are wrapped for
 * concurrent sends with a time and buffer limit: a slow client is closed, never waited for. A broadcast sends to every
 * connection on its own virtual thread, so the caller (e.g. the patch radar poller) never blocks on a slow socket.
 *
 * <p>Limits: {@link PushProperties#maxPerPlayer()} per player (a new one closes the oldest),
 * {@link PushProperties#maxConnections()} in total (more are closed at once with 1013 "try again later"). Every
 * session is pinged every 30 s and closed after {@link PushProperties#maxAge()} with 4001, so the mod reconnects with
 * a fresh token. The mod sends nothing; anything it sends is ignored.
 */
@Component
class WebSocketPushChannel extends TextWebSocketHandler implements PushChannel {

    private static final Logger LOG = LoggerFactory.getLogger(WebSocketPushChannel.class);

    /** Close code: the connection is old, reconnect (with a fresh token). */
    static final CloseStatus RENEW = new CloseStatus(4001, "renew");
    /** Close code: a newer connection of the same player replaced this one. */
    static final CloseStatus REPLACED = new CloseStatus(4002, "replaced");

    private final PushProperties properties;
    private final JsonMapper json;
    private final Clock clock;
    private final Executor sender;
    private final Map<String, Connection> sessions = new ConcurrentHashMap<>();

    @Autowired
    WebSocketPushChannel(PushProperties properties, JsonMapper json, Clock clock) {
        this(properties, json, clock, Executors.newVirtualThreadPerTaskExecutor());
    }

    WebSocketPushChannel(PushProperties properties, JsonMapper json, Clock clock, Executor sender) {
        this.properties = properties;
        this.json = json;
        this.clock = clock;
        this.sender = sender;
    }

    private record Connection(WebSocketSession session, UUID player, Instant openedAt) {
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        Object attribute = session.getAttributes().get(PushHandshakeInterceptor.PLAYER);
        if (!(attribute instanceof AuthenticatedPlayer player)) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        if (sessions.size() >= properties.maxConnections()) {
            session.close(CloseStatus.SERVICE_OVERLOAD);
            return;
        }
        List<Connection> own = new ArrayList<>();
        for (Connection c : sessions.values()) {
            if (c.player().equals(player.uuid())) {
                own.add(c);
            }
        }
        own.sort(Comparator.comparing(Connection::openedAt));
        while (own.size() >= properties.maxPerPlayer()) {
            close(own.removeFirst(), REPLACED);
        }
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session,
                (int) properties.sendTimeout().toMillis(), properties.bufferBytes());
        sessions.put(session.getId(), new Connection(safe, player.uuid(), clock.instant()));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        sessions.remove(session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // The mod only listens.
    }

    @Override
    public void sendToAll(Object message) {
        TextMessage text = new TextMessage(json.writeValueAsString(message));
        int started = 0;
        for (Connection c : sessions.values()) {
            started++;
            sender.execute(() -> send(c, text));
        }
        LOG.info("Push: sending {} to {} connections", message.getClass().getSimpleName(), started);
    }

    @Override
    public int connections() {
        return sessions.size();
    }

    /** Pings every connection and closes those older than the maximum age. */
    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "PT30S")
    public void keepAlive() {
        Instant now = clock.instant();
        PingMessage ping = new PingMessage(ByteBuffer.wrap(new byte[] {'p'}));
        for (Connection c : sessions.values()) {
            // on the sender too: a stalled peer must not hold up the scheduler thread
            if (!now.isBefore(c.openedAt().plus(properties.maxAge()))) {
                sessions.remove(c.session().getId());
                sender.execute(() -> close(c, RENEW));
            } else {
                sender.execute(() -> send(c, ping));
            }
        }
    }

    private boolean send(Connection c, WebSocketMessage<?> message) {
        if (!c.session().isOpen()) {
            sessions.remove(c.session().getId());
            return false;
        }
        try {
            c.session().sendMessage(message);
            return true;
        } catch (IOException | RuntimeException e) {
            close(c, CloseStatus.SESSION_NOT_RELIABLE);
            return false;
        }
    }

    private void close(Connection c, CloseStatus status) {
        sessions.remove(c.session().getId());
        try {
            c.session().close(status);
        } catch (IOException | RuntimeException e) {
            // already gone
        }
    }
}
