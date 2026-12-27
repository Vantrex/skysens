package de.vantrex.skysens.client.backend;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Access to the SkySens backend for every feature: one {@link BackendClient}, one shared login ({@link BackendAuth})
 * and one worker thread for small background calls. BI has its own uploader and query threads but uses the same client
 * and login, so a premium player who also uses BI logs in once. See {@code docs/architecture/bi.md#auth}.
 * <p>
 * The login happens once at game start, for every player, whatever features are on ({@link #start()}); a keeper task
 * on the worker then renews the token without Mojang before it expires, as long as the game runs. Features reuse that
 * session through {@link BackendAuth#session}.
 * <p>
 * The backend address is {@code biCategory.backendUrl} (a persisted name from before the login was shared; hidden,
 * only editable in {@code config.json}).
 */
public final class SkysensBackend {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final SkysensBackend INSTANCE = new SkysensBackend();
    /** Shortest and usual longest wait of the keeper between two runs. Runs without a due renewal cost no request. */
    private static final long KEEPER_MIN_MS = 5_000L;
    private static final long KEEPER_MAX_MS = 10 * 60_000L;
    /** First wait after a failed login or renewal that a retry may fix (backend or Mojang down); doubled up to max. */
    private static final long KEEPER_RETRY_MS = 30_000L;
    /** Wait after Mojang refused the login: retrying without a game restart rarely helps. */
    private static final long KEEPER_REFUSED_MS = 30 * 60_000L;

    private final BackendClient client = new BackendClient();
    private final BackendAuth auth = new BackendAuth(client);
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "SkySens Backend");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    /** Keeper thread only. */
    private long keeperRetryMs;
    private @Nullable String keeperProblem;

    private SkysensBackend() {
    }

    public static SkysensBackend getInstance() {
        return INSTANCE;
    }

    /**
     * Called once from {@code SkysensClient.onInitializeClient()}: logs in once the game has started (the account and
     * Minecraft's services are ready then) and keeps the session alive afterwards.
     */
    public void start() {
        ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> executor.execute(this::keep));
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

    /** Whether a manual retry (settings banner) is running. */
    private final AtomicBoolean retrying = new AtomicBoolean();

    public boolean isRetrying() {
        return retrying.get();
    }

    /**
     * Tries the login again right now, in the background (the "Retry" link of the settings banner). Ignored while a
     * retry runs. The outcome shows in {@link BackendAuth#isMinecraftSessionInvalid()}.
     */
    public void retryLogin() {
        if (!retrying.compareAndSet(false, true)) {
            return;
        }
        executor.execute(() -> {
            try {
                auth.clearRefusal();
                auth.session(origin());
            } catch (BackendAuth.LoginException | IOException | IllegalArgumentException e) {
                LOGGER.info("[SkySens] Backend login retry failed: {}", e.getMessage());
            } catch (RuntimeException e) {
                LOGGER.warn("[SkySens] Backend login retry failed", e);
            } finally {
                retrying.set(false);
            }
        });
    }

    /** The keeper: one run on the worker, then it schedules the next one. Never throws. */
    private void keep() {
        long waitMs;
        try {
            waitMs = Math.min(KEEPER_MAX_MS, auth.maintain(origin()));
            keeperRetryMs = 0;
            keeperProblem = null;
        } catch (IllegalArgumentException e) {
            waitMs = KEEPER_MAX_MS; // invalid backend URL: nothing to do until it is changed
        } catch (BackendAuth.LoginException e) {
            waitMs = e.isTransient() ? retryWait() : KEEPER_REFUSED_MS;
            logProblem(e.getMessage());
        } catch (IOException e) {
            final long retryAfter = e instanceof BackendHttpException http ? http.retryAfterMs() : -1;
            waitMs = Math.max(retryWait(), retryAfter);
            logProblem(e instanceof BackendHttpException http ? http.shortText() : String.valueOf(e));
        } catch (RuntimeException e) {
            waitMs = KEEPER_MAX_MS;
            LOGGER.warn("[SkySens] Backend login keeper failed", e);
        }
        executor.schedule(this::keep, Math.max(KEEPER_MIN_MS, waitMs), TimeUnit.MILLISECONDS);
    }

    private long retryWait() {
        keeperRetryMs = keeperRetryMs == 0 ? KEEPER_RETRY_MS : Math.min(KEEPER_MAX_MS, keeperRetryMs * 2);
        return keeperRetryMs;
    }

    private void logProblem(String problem) {
        if (!problem.equals(keeperProblem)) {
            keeperProblem = problem;
            LOGGER.info("[SkySens] Backend login: {} (trying again later)", problem);
        }
    }
}
