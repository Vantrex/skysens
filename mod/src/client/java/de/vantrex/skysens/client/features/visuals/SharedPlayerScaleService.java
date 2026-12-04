package de.vantrex.skysens.client.features.visuals;

import de.vantrex.skysens.client.backend.BackendAuth;
import de.vantrex.skysens.client.backend.BackendClient;
import de.vantrex.skysens.client.backend.BackendHttpException;
import de.vantrex.skysens.client.backend.SkysensBackend;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.visuals.config.PlayerScaleAccordion;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.PlayerScaleRequest;
import de.vantrex.skysens.shared.bi.api.SharedPlayerScales;
import it.unimi.dsi.fastutil.objects.Object2FloatMap;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Shared player scales (T053, {@code docs/architecture/shared-player-scale.md}).
 * <ul>
 *     <li><b>Seeing</b>: while in a world, the public list of premium players' scales is fetched every
 *     {@link #FETCH_INTERVAL_MS} (no login, {@code If-None-Match}) and published as an immutable
 *     {@code UUID -> scale} map. Rendering only calls {@link #scaleOf(UUID)}: one hash lookup, no allocation, no
 *     network.</li>
 *     <li><b>Sharing</b>: a premium player (the list names the premium players, so nobody else ever logs in) shares
 *     "Own scale" while player scaling and "Share my scale" are on. Changes are sent after {@link #DEBOUNCE_MS} without
 *     further change; turning either off clears it on the backend. The backend still checks premium (403).</li>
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
    /** Returned by {@link #scaleOf} for players without a shared scale. */
    public static final float NONE = Float.NaN;
    /** {@link #acked} and {@link #pending} value for "nothing shared". */
    private static final float CLEARED = 0f;
    /** {@link #acked} before the backend's state is known. */
    private static final float UNKNOWN = -1f;
    private static final Object2FloatMap<UUID> EMPTY = emptyMap();
    /** After {@link #EMPTY}: the constructor-time field initialisers read it. */
    private static final SharedPlayerScaleService INSTANCE = new SharedPlayerScaleService();

    /** Published by the worker, read on the render thread. Immutable once published. */
    private volatile Object2FloatMap<UUID> scales = EMPTY;
    private volatile Set<UUID> premium = Set.of();
    /** The own player's entry of the first list fetched this session, {@link #UNKNOWN} until then. */
    private volatile float ownAtFirstFetch = UNKNOWN;
    private final AtomicBoolean fetching = new AtomicBoolean();
    /** Worker only. */
    private @Nullable String etag;
    private @Nullable String etagOrigin;
    private volatile long nextFetchAt;
    private boolean fetchFailureLogged;

    /** What the backend has for the own player as far as this client knows ({@link #UNKNOWN}, {@link #CLEARED}). */
    private volatile float acked = UNKNOWN;
    /** Client thread: the wanted value and since when it is wanted (debounce). */
    private float pending = UNKNOWN;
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

    /** The shared scale of {@code player}, or {@link #NONE}. Render thread; a single map lookup. */
    public float scaleOf(@NotNull UUID player) {
        return scales.getFloat(player);
    }

    /** Whether any player shares a scale (lets the scale feature stay inactive otherwise). */
    public boolean hasScales() {
        return !scales.isEmpty();
    }

    /** Whether the last fetched list names the own player as premium. */
    public boolean isOwnPremium() {
        final Minecraft minecraft = Minecraft.getInstance();
        return minecraft.getUser() != null && premium.contains(minecraft.getUser().getProfileId());
    }

    /** {@code @ConfigShownWhen} condition of "Share my scale". */
    public static final class OwnPlayerPremium implements BooleanSupplier {
        @Override
        public boolean getAsBoolean() {
            return INSTANCE.isOwnPremium();
        }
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
        final Object2FloatOpenHashMap<UUID> map = new Object2FloatOpenHashMap<>();
        map.defaultReturnValue(NONE);
        if (list.scales() != null) {
            for (final Map.Entry<String, Float> entry : list.scales().entrySet()) {
                final UUID player = parseUuid(entry.getKey());
                final Float scale = entry.getValue();
                // the backend validates too; a value outside the slider range is never rendered
                if (player != null && PlayerScaleRequest.isValid(scale)) {
                    map.put(player, scale.floatValue());
                }
            }
        }
        final Set<UUID> premiumPlayers = new HashSet<>();
        if (list.premium() != null) {
            for (final String uuid : list.premium()) {
                final UUID player = parseUuid(uuid);
                if (player != null) {
                    premiumPlayers.add(player);
                }
            }
        }
        map.trim();
        scales = map.isEmpty() ? EMPTY : map;
        premium = Set.copyOf(premiumPlayers);
        if (ownAtFirstFetch == UNKNOWN) {
            final float own = map.getFloat(Minecraft.getInstance().getUser().getProfileId());
            ownAtFirstFetch = Float.isNaN(own) ? CLEARED : own;
        }
    }

    private static @Nullable UUID parseUuid(@Nullable String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Object2FloatMap<UUID> emptyMap() {
        final Object2FloatOpenHashMap<UUID> map = new Object2FloatOpenHashMap<>(0);
        map.defaultReturnValue(NONE);
        return map;
    }

    // ---- sharing ------------------------------------------------------------------------------------------------

    /** Client thread. Only premium players ever get past the first check, so nobody else logs in. */
    private void share(@NotNull PlayerScaleAccordion config, long now) {
        if (refused || ownAtFirstFetch == UNKNOWN || !isOwnPremium()) {
            return;
        }
        if (acked == UNKNOWN) {
            acked = ownAtFirstFetch; // what the backend had when this session started
        }
        final float wanted = config.enabled && config.shareOwnScale
                ? Math.clamp(config.selfScale, PlayerScaleRequest.MIN_SCALE, PlayerScaleRequest.MAX_SCALE)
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

    private static boolean same(float a, float b) {
        return Math.abs(a - b) < 1e-4f;
    }

    /** Worker thread. */
    private void send(float wanted) {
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
            LOGGER.info("[SkySens] Shared player scale: {}", wanted == CLEARED ? "cleared" : "set to " + wanted);
        } catch (BackendHttpException e) {
            if (e.status() == 403 && ApiErrorCodes.NOT_PREMIUM.equals(e.code())) {
                refused = true;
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

    private static void write(BackendClient client, String origin, BackendAuth.Session session, float wanted)
            throws IOException {
        if (wanted == CLEARED) {
            client.deleteNoContent(origin, ApiPaths.ME_PLAYER_SCALE, session.token());
        } else {
            client.putNoContent(origin, ApiPaths.ME_PLAYER_SCALE, session.token(),
                    "{\"scale\":" + wanted + "}");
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
