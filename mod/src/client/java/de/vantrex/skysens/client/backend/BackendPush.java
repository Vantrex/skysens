package de.vantrex.skysens.client.backend;

import de.vantrex.skysens.shared.bi.api.ApiPaths;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The push channel from the backend ({@code ApiPaths.PUSH}, WebSocket, T087): one connection for the whole mod, with
 * the shared backend login's token on the handshake. Features {@link #addListener listen} for messages (JSON text)
 * and for {@link #addConnectListener (re)connects}, on which they catch up on what they missed (the backend pushes
 * best effort only).
 * <ul>
 *     <li>Opened while someone {@link #keepOpen(long) keeps it open} (called every tick by the features that use it,
 *     e.g. while in a world); closed again when nobody did for {@link #IDLE_CLOSE_MS}.</li>
 *     <li>Reconnects after {@link #MIN_BACKOFF_MS}, doubling up to {@link #MAX_BACKOFF_MS}, with jitter. The backend
 *     closes connections after an hour (4001) so a fresh token is used: that reconnect is immediate.</li>
 *     <li>The backend pings every 30 s (the JDK answers); nothing for {@link #DEAD_MS} counts as a dead
 *     connection.</li>
 * </ul>
 * Connecting runs on {@code SkysensBackend}'s worker thread; listeners are called on the WebSocket's thread.
 */
public final class BackendPush {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final BackendPush INSTANCE = new BackendPush();

    static final long MIN_BACKOFF_MS = 5_000L;
    static final long MAX_BACKOFF_MS = 5 * 60_000L;
    static final long DEAD_MS = 90_000L;
    static final long IDLE_CLOSE_MS = 60_000L;
    private static final int RENEW = 4001;

    private final List<Consumer<String>> listeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> connectListeners = new CopyOnWriteArrayList<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    // guarded by this
    private @Nullable WebSocket socket;
    private boolean connecting;
    private long nextAttemptAt;
    private long backoffMs = MIN_BACKOFF_MS;
    private long wantedUntil;
    private volatile long lastHeardAt;
    private volatile boolean open;
    private boolean failing;
    private boolean idleCheckStarted;

    private BackendPush() {
    }

    public static BackendPush getInstance() {
        return INSTANCE;
    }

    public void addListener(@NotNull Consumer<String> listener) {
        listeners.add(listener);
    }

    public void addConnectListener(@NotNull Runnable listener) {
        connectListeners.add(listener);
    }

    /** Whether the connection is open now. */
    public boolean isOpen() {
        return open;
    }

    /** Keeps the connection open (connects if due); call it regularly while it is wanted. Never blocks. */
    public synchronized void keepOpen(long now) {
        wantedUntil = now + IDLE_CLOSE_MS;
        if (!idleCheckStarted) {
            idleCheckStarted = true;
            SkysensBackend.getInstance().executor().scheduleWithFixedDelay(
                    () -> closeIfIdle(System.currentTimeMillis()), 30, 30, TimeUnit.SECONDS);
        }
        final WebSocket current = socket;
        if (current != null && open && now - lastHeardAt > DEAD_MS) {
            LOGGER.info("Push: nothing heard for {} s, reconnecting", DEAD_MS / 1000);
            current.abort();
            closed(current, now, false);
        }
        if (socket != null || connecting || now < nextAttemptAt) {
            return;
        }
        connecting = true;
        SkysensBackend.getInstance().executor().execute(this::connect);
    }

    /** Closes the connection when nobody kept it open lately (checked every 30 s once it was wanted). */
    private synchronized void closeIfIdle(long now) {
        if (socket != null && now > wantedUntil) {
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "idle");
            socket = null;
            open = false;
        }
    }

    private void connect() {
        final long now = System.currentTimeMillis();
        try {
            final SkysensBackend backend = SkysensBackend.getInstance();
            final String origin = backend.origin();
            final String token = backend.auth().session(origin).token();
            final URI uri = URI.create(origin.replaceFirst("^http", "ws") + ApiPaths.PUSH);
            final WebSocket ws = http.newWebSocketBuilder()
                    .header("Authorization", "Bearer " + token)
                    .connectTimeout(Duration.ofSeconds(10))
                    .buildAsync(uri, new Listener())
                    .get(15, TimeUnit.SECONDS);
            synchronized (this) {
                connecting = false;
                socket = ws;
                open = true;
                lastHeardAt = System.currentTimeMillis();
                backoffMs = MIN_BACKOFF_MS;
                if (failing) {
                    failing = false;
                }
            }
            LOGGER.info("Push: connected");
            for (Runnable listener : connectListeners) {
                runQuietly(listener);
            }
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            synchronized (this) {
                connecting = false;
                if (!failing) {
                    failing = true;
                    LOGGER.warn("Push: connecting failed ({}); retrying with backoff", e.getClass().getSimpleName());
                }
                scheduleRetry(now);
            }
        }
    }

    /** {@code ws} closed; ignored if it is not the current connection. */
    private synchronized void closed(WebSocket ws, long now, boolean renew) {
        if (socket != ws) {
            return;
        }
        socket = null;
        open = false;
        if (renew) {
            nextAttemptAt = now;
            backoffMs = MIN_BACKOFF_MS;
        } else {
            scheduleRetry(now);
        }
    }

    private void scheduleRetry(long now) {
        final long jitter = ThreadLocalRandom.current().nextLong(backoffMs / 4 + 1);
        nextAttemptAt = now + backoffMs + jitter;
        backoffMs = Math.min(MAX_BACKOFF_MS, backoffMs * 2);
    }

    private static void runQuietly(Runnable runnable) {
        try {
            runnable.run();
        } catch (RuntimeException e) {
            LOGGER.warn("Push: listener failed", e);
        }
    }

    private final class Listener implements WebSocket.Listener {

        private final StringBuilder text = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            lastHeardAt = System.currentTimeMillis();
            text.append(data);
            if (last) {
                final String message = text.toString();
                text.setLength(0);
                for (Consumer<String> listener : listeners) {
                    runQuietly(() -> listener.accept(message));
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPing(WebSocket webSocket, ByteBuffer message) {
            lastHeardAt = System.currentTimeMillis();
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            LOGGER.info("Push: closed by the backend ({} {})", statusCode, reason);
            closed(webSocket, System.currentTimeMillis(), statusCode == RENEW);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            LOGGER.info("Push: connection lost ({})", error.getClass().getSimpleName());
            closed(webSocket, System.currentTimeMillis(), false);
        }
    }
}
