package de.vantrex.skysens.backend.push.adapter.out.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.push.application.service.PushProperties;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The push channel over a real socket (embedded Tomcat, JDK WebSocket client like the mod's), without the database:
 * a stand-in for the bearer token filter accepts the token "good".
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = PushWebSocketServerTest.App.class)
class PushWebSocketServerTest {

    @SpringBootConfiguration
    @ImportAutoConfiguration({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class, JacksonAutoConfiguration.class})
    @EnableConfigurationProperties(PushProperties.class)
    @Import({PushWebSocketConfig.class, WebSocketPushChannel.class})
    static class App {

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }

        @Bean
        OncePerRequestFilter fakeBearerFilter() {
            return new OncePerRequestFilter() {
                @Override
                protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                        FilterChain chain) throws ServletException, IOException {
                    if (!"Bearer good".equals(request.getHeader("Authorization"))) {
                        response.sendError(401);
                        return;
                    }
                    request.setAttribute(AuthenticatedPlayer.class.getName(),
                            new AuthenticatedPlayer(UUID.randomUUID(), "Tester"));
                    chain.doFilter(request, response);
                }
            };
        }
    }

    record Hello(String type, int n) {
    }

    @LocalServerPort
    int port;
    @Autowired
    WebSocketPushChannel channel;

    private final HttpClient http = HttpClient.newHttpClient();

    private WebSocket connect(String token, BlockingQueue<String> received) throws Exception {
        return http.newWebSocketBuilder()
                .header("Authorization", "Bearer " + token)
                .buildAsync(URI.create("ws://localhost:" + port + ApiPaths.PUSH), new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        received.add(data.toString());
                        webSocket.request(1);
                        return null;
                    }
                })
                .get(10, TimeUnit.SECONDS);
    }

    @Test
    void aLoggedInClientReceivesBroadcasts() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        WebSocket socket = connect("good", received);
        for (int i = 0; i < 50 && channel.connections() == 0; i++) {
            Thread.sleep(20);
        }
        assertThat(channel.connections()).isEqualTo(1);

        channel.sendToAll(new Hello("hello", 7));

        assertThat(received.poll(10, TimeUnit.SECONDS)).isEqualTo("{\"type\":\"hello\",\"n\":7}");
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "bye").get(5, TimeUnit.SECONDS);
    }

    @Test
    void aClientWithoutValidTokenIsRefused() {
        assertThatThrownBy(() -> connect("bad", new LinkedBlockingQueue<>()))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(WebSocketHandshakeException.class);
    }
}
