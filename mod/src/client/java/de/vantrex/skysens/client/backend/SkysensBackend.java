package de.vantrex.skysens.client.backend;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Access to the SkySens backend for every feature: one {@link BackendClient}, one shared login ({@link BackendAuth})
 * and one worker thread for small background calls. BI has its own uploader and query threads but uses the same client
 * and login, so a premium player who also uses BI logs in once. See {@code docs/architecture/bi.md#auth}.
 * <p>
 * The backend address is {@code biCategory.backendUrl} (a persisted name from before the login was shared; hidden,
 * only editable in {@code config.json}).
 */
public final class SkysensBackend {

    private static final SkysensBackend INSTANCE = new SkysensBackend();

    private final BackendClient client = new BackendClient();
    private final BackendAuth auth = new BackendAuth(client);
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "SkySens Backend");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private SkysensBackend() {
    }

    public static SkysensBackend getInstance() {
        return INSTANCE;
    }

    public @NotNull BackendClient client() {
        return client;
    }

    public @NotNull BackendAuth auth() {
        return auth;
    }

    /**
     * A daemon worker for short blocking backend calls of features (not BI, which has its own threads). Tasks run one
     * after another and must catch their own exceptions.
     */
    public @NotNull ScheduledExecutorService executor() {
        return executor;
    }

    /**
     * The configured backend origin, normalised like the login hash expects it.
     *
     * @throws IllegalArgumentException the configured URL is not a valid http(s) URL
     */
    public @NotNull String origin() {
        return JoinHash.normaliseOrigin(Objects.requireNonNullElse(SkysensConfig.getInstance().biCategory.backendUrl, ""));
    }
}
