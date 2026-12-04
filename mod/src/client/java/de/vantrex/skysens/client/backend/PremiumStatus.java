package de.vantrex.skysens.client.backend;

import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.persistence.SimpleKeyValueRepository;
import de.vantrex.skysens.shared.bi.api.AccountDto;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * Whether the own account is a premium SkySens player (T057, {@code docs/architecture/shared-player-scale.md}). The
 * backend no longer publishes who is premium; the only source is the authenticated {@code GET /me}.
 * <ul>
 *     <li>{@link #requestCheck()} (called when the SkySens settings open) asks {@code /me} on the backend worker, logging
 *     in if needed, but only when there is no cached answer younger than {@link #TTL_MS}.</li>
 *     <li>The answer is cached in memory and on disk ({@code SimpleKeyValueRepository}, key {@code premium.<uuid>}, value
 *     {@code <0|1>:<epoch ms>}). A stale answer still counts for {@link #isPremium()}: sharing keeps working until the
 *     next check says otherwise, and the backend answers 403 for anyone who isn't premium anyway.</li>
 *     <li>Whenever {@link BackendAuth} logs in or renews its token (the login at game start, renewals) a stale answer
 *     is refreshed with that token, without a login of its own.</li>
 *     <li>One check at a time; after a failure no new check for {@link #FAILURE_BACKOFF_MS}.</li>
 * </ul>
 */
public final class PremiumStatus {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");

    /** How long an answer is trusted without asking again. */
    static final long TTL_MS = 24 * 60 * 60_000L;
    /** After a failed check (backend down, login refused) the settings don't trigger another one for this long. */
    static final long FAILURE_BACKOFF_MS = 10 * 60_000L;
    private static final String KEY_PREFIX = "premium.";
    private static final PremiumStatus INSTANCE = new PremiumStatus();

    private record Entry(@NotNull UUID account, boolean premium, long checkedAt) {
    }

    /** The answer for {@link #entryAccount}, or null when there is none. Published for the render and tick threads. */
    private volatile @Nullable Entry entry;
    /** The account {@link #entry} was loaded for; a different account in the client reloads it from disk. */
    private volatile @Nullable UUID entryAccount;
    private final AtomicBoolean checking = new AtomicBoolean();
    private volatile long retryAt;
    private boolean failureLogged;
    /** Counts answers, so a screen can notice that the status may have changed. */
    private final AtomicInteger version = new AtomicInteger();

    private PremiumStatus() {
    }

    public static PremiumStatus getInstance() {
        return INSTANCE;
    }

    /** Called once from {@code SkysensClient.onInitializeClient()}. */
    public void init() {
        SkysensBackend.getInstance().auth().addLoginListener(this::onLogin);
    }

    /** Whether the cached answer for the own account says premium; false while nothing is known. Cheap. */
    public boolean isPremium() {
        final Entry current = current();
        return current != null && current.premium();
    }

    /** Changes whenever an answer arrived, whether or not it differs from the cached one. */
    public int version() {
        return version.get();
    }

    /**
     * Checks in the background unless the cached answer is fresh, a check is running, or the last one failed
     * recently. Never blocks; the result shows through {@link #isPremium()} / {@link #version()}.
     */
    public void requestCheck() {
        final long now = System.currentTimeMillis();
        if (isFresh(current(), now) || now < retryAt || !checking.compareAndSet(false, true)) {
            return;
        }
        SkysensBackend.getInstance().executor().execute(this::check);
    }

    private void check() {
        try {
            final SkysensBackend backend = SkysensBackend.getInstance();
            final String origin = backend.origin();
            BackendAuth.Session session = backend.auth().session(origin);
            try {
                fetch(origin, session);
            } catch (BackendHttpException e) {
                if (e.status() != 401) {
                    throw e;
                }
                backend.auth().invalidate(session);
                session = backend.auth().session(origin);
                fetch(origin, session);
            }
            retryAt = 0;
            failureLogged = false;
        } catch (IOException | BackendAuth.LoginException | RuntimeException e) {
            failed(e instanceof BackendHttpException http ? http.shortText() : e.toString());
        } finally {
            checking.set(false);
        }
    }

    /** A login happened for some other reason: a stale answer is refreshed with the new token, no extra login. */
    private void onLogin(@NotNull BackendAuth.Session session) {
        if (isFresh(current(), System.currentTimeMillis()) || !checking.compareAndSet(false, true)) {
            return;
        }
        SkysensBackend.getInstance().executor().execute(() -> {
            try {
                fetch(session.origin(), session);
                retryAt = 0;
            } catch (IOException | RuntimeException e) {
                // the caller's own work goes on; the next settings open or login tries again
                failed(e instanceof BackendHttpException http ? http.shortText() : e.toString());
            } finally {
                checking.set(false);
            }
        });
    }

    private void fetch(String origin, BackendAuth.Session session) throws IOException {
        final AccountDto account = SkysensBackend.getInstance().client()
                .get(origin, ApiPaths.ME, session.token(), AccountDto.class);
        store(session.playerUuid(), account.premium(), System.currentTimeMillis());
    }

    /** The backend refused a premium-only call (403 {@code not_premium}): the cached "premium" was wrong or is out of date. */
    public void markNotPremium(@NotNull UUID account) {
        store(account, false, System.currentTimeMillis());
    }

    private void failed(String problem) {
        retryAt = System.currentTimeMillis() + FAILURE_BACKOFF_MS;
        if (!failureLogged) {
            failureLogged = true;
            LOGGER.info("[SkySens] Premium status: could not check it ({}), not asking again for a while", problem);
        }
    }

    private void store(UUID account, boolean premium, long now) {
        entryAccount = account;
        entry = new Entry(account, premium, now);
        final SimpleKeyValueRepository repository = RepositoryRegistry.KEY_VALUE_REPOSITORY;
        if (repository != null) {
            repository.put(KEY_PREFIX + account, (premium ? "1:" : "0:") + now);
        }
        version.incrementAndGet();
    }

    private static boolean isFresh(@Nullable Entry entry, long now) {
        return entry != null && now - entry.checkedAt() >= 0 && now - entry.checkedAt() < TTL_MS;
    }

    /** The answer for the account that is playing now: from memory, else from disk once per account. */
    private @Nullable Entry current() {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getUser() == null) {
            return null;
        }
        final UUID account = minecraft.getUser().getProfileId();
        if (!account.equals(entryAccount)) {
            entry = load(account);
            entryAccount = account;
        }
        return entry;
    }

    private static @Nullable Entry load(UUID account) {
        final SimpleKeyValueRepository repository = RepositoryRegistry.KEY_VALUE_REPOSITORY;
        if (repository == null) {
            return null;
        }
        final Object stored = repository.get(KEY_PREFIX + account);
        if (!(stored instanceof String text)) {
            return null;
        }
        try {
            final int colon = text.indexOf(':');
            return new Entry(account, text.substring(0, colon).equals("1"), Long.parseLong(text.substring(colon + 1)));
        } catch (RuntimeException e) {
            return null; // hand-edited or unknown format: ask again
        }
    }

    /** {@code @ConfigShownWhen} condition of "Share my scale". */
    public static final class OwnPlayerPremium implements BooleanSupplier {
        @Override
        public boolean getAsBoolean() {
            return INSTANCE.isPremium();
        }
    }
}
