package de.vantrex.skysens.client.features.visuals;

import de.vantrex.skysens.client.backend.BackendAuth;
import de.vantrex.skysens.client.backend.BackendClient;
import de.vantrex.skysens.client.backend.BackendHttpException;
import de.vantrex.skysens.client.backend.PremiumStatus;
import de.vantrex.skysens.client.backend.SkysensBackend;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.visuals.config.PlayerScaleAccordion;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.PlayerScaleRequest;
import de.vantrex.skysens.shared.bi.api.SharedPlayerScales;
import de.vantrex.skysens.shared.bi.api.PlayerShape;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Shared player scales (T053, {@code docs/architecture/shared-player-scale.md}).
 * <ul>
 *     <li><b>Seeing</b>: while in a world, the public list of premium players' shapes is fetched every
 *     {@link #FETCH_INTERVAL_MS} (no login, {@code If-None-Match}) and published as an immutable
 *     {@code UUID -> shape} map (per axis since T058; a backend before T058 only sends uniform scales). Rendering only
 *     calls {@link #shapeOf(UUID)}: one hash lookup, no allocation, no network.</li>
 *     <li><b>Sharing</b>: a premium player ({@link PremiumStatus}, the cached answer of {@code GET /me}; nobody else
 *     ever logs in for this) shares the own shape ("Own scale" times "Own X/Y/Z") while player scaling and "Share my
 *     scale" are on. Changes are sent after {@link #DEBOUNCE_MS} without further change; turning either off clears it
 *     on the backend. The backend still checks premium (403).</li>
 * </ul>
 * The decisions run on the client tick (cheap field reads); network calls run on {@link SkysensBackend#executor()}.
 */
public final class SharedPlayerScaleService {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");

    static final long FETCH_INTERVAL_MS = 5 * 60_000L;
    /** Next try after the list could not be fetched. */
    static final long FETCH_RETRY_MS = 60_000L;
    static final long DEBOUNCE_MS = 2_000L;
    static final long SHARE_RETRY_MIN_MS = 60_000L;
    static final long SHARE_RETRY_MAX_MS = 10 * 60_000L;
    /** {@link #acked} and {@link #pending} value for "nothing shared" (compared by identity). */
    private static final PlayerShape CLEARED = new PlayerShape(0f, 0f, 0f);
    /** {@link #acked} before the backend's state is known (compared by identity). */
    private static final PlayerShape UNKNOWN = new PlayerShape(-1f, -1f, -1f);
    private static final Object2ObjectMap<UUID, PlayerShape> EMPTY = emptyMap();
    /** After {@link #EMPTY}: the constructor-time field initialisers read it. */
    private static final SharedPlayerScaleService INSTANCE = new SharedPlayerScaleService();

    /** Published by the worker, read on the render thread. Immutable once published. */
    private volatile Object2ObjectMap<UUID, PlayerShape> shapes = EMPTY;
    /** The own player's entry of the first list fetched this session, {@link #UNKNOWN} until then. */
    private volatile PlayerShape ownAtFirstFetch = UNKNOWN;
    private final AtomicBoolean fetching = new AtomicBoolean();
    /** Worker only. */
    private @Nullable String etag;
    private @Nullable String etagOrigin;
    private volatile long nextFetchAt;
    private boolean fetchFailureLogged;

    /** What the backend has for the own player as far as this client knows ({@link #UNKNOWN}, {@link #CLEARED}). */
    private volatile PlayerShape acked = UNKNOWN;
    /** Client thread: the wanted value and since when it is wanted (debounce). */
    private PlayerShape pending = UNKNOWN;
    private long pendingSince;
    private final AtomicBoolean sending = new AtomicBoolean();
    private volatile long shareRetryAt;
    private volatile long shareBackoffMs;
    /** The backend refused (403 not_premium) this session: no further tries. */
    private volatile boolean refused;
    private boolean shareFailureLogged;

    private SharedPlayerScaleService() {
    }

    public static SharedPlayerScaleService getInstance() {
        return INSTANCE;
    }

    /** Called once from {@code SkysensClient.onInitializeClient()}, after the config was loaded. */
    public void init() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
    }

    /** The shared shape of {@code player}, or {@code null}. Render thread; a single map lookup. */
    public @Nullable PlayerShape shapeOf(@NotNull UUID player) {
        return shapes.get(player);
    }

    /** Whether any player shares a scale (lets the scale feature stay inactive otherwise). */
    public boolean hasScales() {
        return !shapes.isEmpty();
    }

    private void tick() {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        final PlayerScaleAccordion config = SkysensConfig.getInstance().visualsCategory.playerScale;
        final long now = System.currentTimeMillis();
        // both off: no fetching; sharing still runs, so turning "Share my scale" off clears it on the backend
        if ((config.showSharedScales || config.shareOwnScale) && now >= nextFetchAt
                && fetching.compareAndSet(false, true)) {
            nextFetchAt = now + FETCH_INTERVAL_MS;
            SkysensBackend.getInstance().executor().execute(this::fetch);
        }
        share(config, now);
    }

    // ---- seeing -------------------------------------------------------------------------------------------------

    private void fetch() {
        try {
            final SkysensBackend backend = SkysensBackend.getInstance();
            final String origin = backend.origin();
            if (!origin.equals(etagOrigin)) {
                etag = null;
                etagOrigin = origin;
            }
            final BackendClient.PublicResponse<SharedPlayerScales> response = backend.client()
                    .getPublic(origin, ApiPaths.PUBLIC_PLAYER_SCALES, etag, SharedPlayerScales.class);
            if (response.body() != null) {
                publish(response.body());
            }
            etag = response.etag();
            fetchFailureLogged = false;
        } catch (IOException | RuntimeException e) {
            nextFetchAt = System.currentTimeMillis() + FETCH_RETRY_MS;
            if (!fetchFailureLogged) {
                fetchFailureLogged = true;
                LOGGER.info("[SkySens] Shared player scales: could not fetch the list ({}), retrying later",
                        e instanceof BackendHttpException http ? http.shortText() : e.toString());
            }
        } finally {
            fetching.set(false);
        }
    }

    private void publish(@NotNull SharedPlayerScales list) {
        final Object2ObjectOpenHashMap<UUID, PlayerShape> map = new Object2ObjectOpenHashMap<>();
        // the backend validates too; a value outside the slider range is never rendered
        if (list.shapes() != null) {
            for (final Map.Entry<String, PlayerShape> entry : list.shapes().entrySet()) {
                final UUID player = parseUuid(entry.getKey());
                final PlayerShape shape = entry.getValue();
                if (player != null && shape != null && shape.isValid()) {
                    map.put(player, shape);
                }
            }
        }
        // a backend before T058 sends no shapes: everyone uniform
        if (list.scales() != null) {
            for (final Map.Entry<String, Float> entry : list.scales().entrySet()) {
                final UUID player = parseUuid(entry.getKey());
                final Float scale = entry.getValue();
                if (player != null && !map.containsKey(player) && PlayerScaleRequest.isValid(scale)) {
                    map.put(player, PlayerShape.uniform(scale));
                }
            }
        }
        map.trim();
        shapes = map.isEmpty() ? EMPTY : map;
        if (ownAtFirstFetch == UNKNOWN) {
            final PlayerShape own = map.get(Minecraft.getInstance().getUser().getProfileId());
            ownAtFirstFetch = own == null ? CLEARED : own;
        }
    }

    private static @Nullable UUID parseUuid(@Nullable String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Object2ObjectMap<UUID, PlayerShape> emptyMap() {
        return new Object2ObjectOpenHashMap<>(0);
    }

    // ---- sharing ------------------------------------------------------------------------------------------------

    /** Client thread. Only premium players ever get past the first check, so nobody else logs in. */
    private void share(@NotNull PlayerScaleAccordion config, long now) {
        if (refused || ownAtFirstFetch == UNKNOWN || !PremiumStatus.getInstance().isPremium()) {
            return;
        }
        if (acked == UNKNOWN) {
            acked = ownAtFirstFetch; // what the backend had when this session started
        }
        // already clamped to the shareable range: the shape others see is exactly the own render
        final PlayerShape wanted = config.enabled && config.shareOwnScale
                ? new PlayerShape(config.ownX(), config.ownY(), config.ownZ())
                : CLEARED;
        if (same(wanted, acked)) {
            pending = wanted;
            return;
        }
        if (!same(wanted, pending)) {
            pending = wanted;
            pendingSince = now;
            return;
        }
        if (now - pendingSince < DEBOUNCE_MS || now < shareRetryAt || !sending.compareAndSet(false, true)) {
            return;
        }
        SkysensBackend.getInstance().executor().execute(() -> send(wanted));
    }

    /** Sentinels by identity, shapes per axis (a change of the width or depth alone is a change). */
    private static boolean same(PlayerShape a, PlayerShape b) {
        if (a == UNKNOWN || b == UNKNOWN || a == CLEARED || b == CLEARED) {
            return a == b;
        }
        return a.approximatelyEquals(b, 1e-4f);
    }

    /** Worker thread. */
    private void send(PlayerShape wanted) {
        final SkysensBackend backend = SkysensBackend.getInstance();
        final BackendAuth auth = backend.auth();
        try {
            final String origin = backend.origin();
            BackendAuth.Session session = auth.session(origin);
            try {
                write(backend.client(), origin, session, wanted);
            } catch (BackendHttpException e) {
                if (e.status() != 401) {
                    throw e;
                }
                auth.invalidate(session);
                session = auth.session(origin);
                write(backend.client(), origin, session, wanted);
            }
            acked = wanted;
            shareBackoffMs = 0;
            shareRetryAt = 0;
            shareFailureLogged = false;
            LOGGER.info("[SkySens] Shared player scale: {}", wanted == CLEARED ? "cleared"
                    : "set to x " + wanted.x() + ", y " + wanted.y() + ", z " + wanted.z());
        } catch (BackendHttpException e) {
            if (e.status() == 403 && ApiErrorCodes.NOT_PREMIUM.equals(e.code())) {
                refused = true;
                PremiumStatus.getInstance().markNotPremium(Minecraft.getInstance().getUser().getProfileId());
                LOGGER.info("[SkySens] Shared player scale: the backend says this account is not premium");
            } else {
                failed(e.shortText(), e.retryAfterMs());
            }
        } catch (IOException | BackendAuth.LoginException | RuntimeException e) {
            failed(e.toString(), -1);
        } finally {
            sending.set(false);
        }
    }

    private static void write(BackendClient client, String origin, BackendAuth.Session session, PlayerShape wanted)
            throws IOException {
        if (wanted == CLEARED) {
            client.deleteNoContent(origin, ApiPaths.ME_PLAYER_SCALE, session.token());
        } else {
            // "scale" (the height) too, so a backend before T058 still accepts it
            client.putNoContent(origin, ApiPaths.ME_PLAYER_SCALE, session.token(),
                    "{\"scale\":" + wanted.uniformScale() + ",\"x\":" + wanted.x() + ",\"y\":" + wanted.y()
                            + ",\"z\":" + wanted.z() + "}");
        }
    }

    private void failed(String problem, long retryAfterMs) {
        final long backoff = shareBackoffMs == 0 ? SHARE_RETRY_MIN_MS : Math.min(SHARE_RETRY_MAX_MS, shareBackoffMs * 2);
        shareBackoffMs = backoff;
        shareRetryAt = System.currentTimeMillis() + Math.max(backoff, retryAfterMs);
        if (!shareFailureLogged) {
            shareFailureLogged = true;
            LOGGER.info("[SkySens] Shared player scale: could not update it ({}), retrying later", problem);
        }
    }
}
