package de.vantrex.skysens.backend.push.adapter.out.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.push.application.service.PushProperties;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

/** The channel's session rules with mocked sessions: limits, broadcast, ping and the maximum age. */
class WebSocketPushChannelTest {

    private final MutableClock clock = new MutableClock();
    private final WebSocketPushChannel channel = new WebSocketPushChannel(
            new PushProperties(2, 3, Duration.ofHours(1), Duration.ofSeconds(5), 1 << 16),
            JsonMapper.builder().build(), clock, Runnable::run);
    private int ids;

    private WebSocketSession session(UUID player) throws Exception {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        if (player != null) {
            attributes.put(PushHandshakeInterceptor.PLAYER, new AuthenticatedPlayer(player, "P"));
        }
        when(session.getId()).thenReturn("s" + ids++);
        when(session.getAttributes()).thenReturn(attributes);
        when(session.isOpen()).thenReturn(true);
        channel.afterConnectionEstablished(session);
        return session;
    }

    record Hello(String type, int n) {
    }

    @Test
    void broadcastsJsonToEveryConnection() throws Exception {
        WebSocketSession a = session(UUID.randomUUID());
        WebSocketSession b = session(UUID.randomUUID());

        channel.sendToAll(new Hello("hello", 1));

        ArgumentCaptor<TextMessage> sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(a).sendMessage(sent.capture());
        assertThat(sent.getValue().getPayload()).isEqualTo("{\"type\":\"hello\",\"n\":1}");
        verify(b).sendMessage(any(TextMessage.class));
        assertThat(channel.connections()).isEqualTo(2);
    }

    @Test
    void aSessionWithoutPlayerIsClosed() throws Exception {
        WebSocketSession anonymous = session(null);

        verify(anonymous).close(CloseStatus.POLICY_VIOLATION);
        assertThat(channel.connections()).isZero();
    }

    @Test
    void aThirdConnectionOfAPlayerReplacesTheOldest() throws Exception {
        UUID player = UUID.randomUUID();
        WebSocketSession first = session(player);
        clock.advance(Duration.ofSeconds(1));
        session(player);
        clock.advance(Duration.ofSeconds(1));
        session(player);

        verify(first).close(WebSocketPushChannel.REPLACED);
        assertThat(channel.connections()).isEqualTo(2);
    }

    @Test
    void refusesConnectionsOverTheTotal() throws Exception {
        session(UUID.randomUUID());
        session(UUID.randomUUID());
        session(UUID.randomUUID());
        WebSocketSession fourth = session(UUID.randomUUID());

        verify(fourth).close(CloseStatus.SERVICE_OVERLOAD);
        assertThat(channel.connections()).isEqualTo(3);
    }

    @Test
    void pingsAndClosesConnectionsOlderThanTheMaximumAge() throws Exception {
        WebSocketSession old = session(UUID.randomUUID());
        clock.advance(Duration.ofMinutes(30));
        WebSocketSession young = session(UUID.randomUUID());
        clock.advance(Duration.ofMinutes(30));

        channel.keepAlive();

        verify(old).close(WebSocketPushChannel.RENEW);
        verify(old, never()).sendMessage(any(PingMessage.class));
        verify(young).sendMessage(any(PingMessage.class));
        assertThat(channel.connections()).isEqualTo(1);
    }

    @Test
    void aFailingSendClosesThatConnectionOnly() throws Exception {
        WebSocketSession broken = session(UUID.randomUUID());
        WebSocketSession fine = session(UUID.randomUUID());
        Mockito.doThrow(new IOException("gone")).when(broken).sendMessage(any());

        channel.sendToAll(new Hello("hello", 2));

        verify(fine).sendMessage(any(TextMessage.class));
        assertThat(channel.connections()).isEqualTo(1);
    }

    static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-08T12:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
