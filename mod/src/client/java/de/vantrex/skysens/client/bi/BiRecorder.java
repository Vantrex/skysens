package de.vantrex.skysens.client.bi;

import com.google.gson.Gson;
import de.vantrex.skysens.client.backend.BackendAuth;
import de.vantrex.skysens.client.backend.BackendClient;
import de.vantrex.skysens.client.backend.SkysensBackend;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The BI API for features: {@code BiRecorder.getInstance().record(BiEvent...)}. Also wires the BI services together
 * at startup ({@link #init()}). See {@code docs/architecture/bi.md#mod-side}.
 * <ul>
 *     <li>{@link #record(BiEvent)} fills in the envelope (event id, time, session, profile, island, zone), always
 *     feeds {@link BiSessionCache}, and hands the event to the upload queue only while a tracked session is running
 *     (BI on and on SkyBlock, logged in or not). It never blocks: the queue writes on its own thread and all
 *     network work happens on the uploader thread.</li>
 *     <li>BI off: nothing is written to the queue and nothing is sent. Turning it off keeps the queue on disk.</li>
 * </ul>
 * Call it on the client thread.
 */
public final class BiRecorder {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final BiRecorder INSTANCE = new BiRecorder();
    /** How long the game's shutdown may wait for the queue to write its last lines (disk only, no network). */
    private static final long SHUTDOWN_FLUSH_MS = 500L;
    /** How long the game's shutdown may wait for the last networth reading (local work only). */
    private static final long NETWORTH_SHUTDOWN_MS = 1_500L;

    private final Gson gson = new Gson();
    private final BiStatus status = new BiStatus();
    private final BiSessionCache cache = new BiSessionCache();
    /** Features that react to recorded events (type, coins), e.g. the purse attribution. Called on the recording thread. */
    private final List<BiConsumer<String, Double>> observers = new CopyOnWriteArrayList<>();
    private final BiSessionTracker tracker = new BiSessionTracker(this);
    private final NetworthRecorder networth = new NetworthRecorder(this, tracker);
    private final Set<String> invalidTypesLogged = new HashSet<>();
    private @Nullable BiQueue queue;
    private @Nullable BiUploader uploader;
    private @Nullable BiQueryService queries;
    private final BiCoopShare coopShare = new BiCoopShare(() -> {
        final BiUploader current = uploader;
        if (current != null) {
            current.wake();
        }
    });
    private volatile boolean capWarned;
    private volatile boolean capLogged;
    private volatile boolean capWarningPending;
    /** Client thread only. */
    private @Nullable String lastBackendUrl;
    /** Opens the dashboard ({@code true}: with the delete confirmation); set by {@code features/bi}. */
    private @Nullable java.util.function.Consumer<Boolean> dashboardOpener;

    private BiRecorder() {
    }

    public static BiRecorder getInstance() {
        return INSTANCE;
    }

    /** Called once from {@code SkysensClient.onInitializeClient()}, after the config was loaded. */
    public void init() {
        final Path root = FabricLoader.getInstance().getConfigDir().resolve("skysens").resolve("bi").resolve("queue");
        final BiQueue queue = new BiQueue(root, this::onSegmentClosed);
        final BackendClient client = SkysensBackend.getInstance().client();
        final BackendAuth auth = SkysensBackend.getInstance().auth();
        this.queue = queue;
        this.uploader = new BiUploader(queue, client, auth, status, new BiMigration(), coopShare,
                BiRecorder::account);
        this.queries = new BiQueryService(client, auth, uploader, BiRecorder::account);
        tracker.register();
        networth.start(queue);
        new BiExtrasRecorder(this).register();
        new BiDropRecorder(this).register();
        // runs before the shutdown hooks; only local disk work, the upload on quit is best effort
        ClientLifecycleEvents.CLIENT_STOPPING.register(client1 -> shutdown());
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        BiDevCommand.registerInDevEnvironment(this);
        uploader.start();
        // the size limit also applies to what an earlier run left and to a lowered limit, not only on segment close
        queue.schedule(this::applyQueueLimit, 30);
    }

    /**
     * Records an event. Always counted in the session cache; queued for upload only while BI is on and a tracked
     * session runs. Never blocks.
     */
    public void record(@NotNull BiEvent event) {
        final UUID session = tracker.sessionId();
        final LocationService location = LocationService.getInstance();
        final boolean onSkyBlock = tracker.isOnSkyBlock();
        final String profileId = event.profileId != null ? event.profileId
                : ProfileService.getInstance().getCurrentProfileId();
        final String mode = onSkyBlock ? location.getCurrentMode() : null;
        final String island = event.islandSet ? event.island : mode;
        // the zone is the live one: it only describes the event if the event is about the island the player is on
        final String zone = onSkyBlock && location.getCurrentZone() != null && java.util.Objects.equals(island, mode)
                ? LocationService.getZoneName(location.getCurrentZone()) : null;
        final EventDto dto = new EventDto(
                UUID.randomUUID().toString(),
                event.type,
                event.kind.name(),
                event.occurredAt != null ? event.occurredAt : System.currentTimeMillis(),
                event.durationMs,
                EventValidator.isUuid(profileId) ? profileId.toLowerCase(java.util.Locale.ROOT) : null,
                session == null ? null : session.toString(),
                island,
                zone,
                event.key,
                event.amount,
                event.coins,
                event.source,
                event.attributes);
        // networth.* coins are values held, not gains: never session totals or purse attribution
        if (!dto.type().startsWith(EventTypes.NETWORTH_PREFIX)) {
            cache.add(dto.type(), event.kind, dto.key(), dto.amount(), dto.coins(), dto.durationMs());
            for (final BiConsumer<String, Double> observer : observers) {
                observer.accept(dto.type(), dto.coins());
            }
        }
        final BiQueue queue = this.queue;
        if (queue == null || !tracker.isTracking() || session == null) {
            return;
        }
        final Optional<String> problem = EventValidator.validate(dto);
        if (problem.isPresent()) {
            if (invalidTypesLogged.add(dto.type())) {
                LOGGER.warn("[SkySens] BI: not queueing invalid {} event: {}", dto.type(), problem.get());
            }
            return;
        }
        final UUID account = account();
        if (account == null) {
            return;
        }
        queue.submit(account, gson.toJson(dto));
    }

    /**
     * Queues finished events of the networth recorder as they are, in order: no session cache, no observers (their
     * {@code coins} are values held). Validated by the caller. Any thread.
     *
     * @return false if the queue is not set up yet
     */
    boolean enqueue(@NotNull UUID account, @NotNull List<EventDto> events) {
        final BiQueue queue = this.queue;
        if (queue == null) {
            return false;
        }
        for (final EventDto event : events) {
            queue.submit(account, gson.toJson(event));
        }
        return true;
    }

    /** The networth recorder (session end hook, delete my data). */
    NetworthRecorder networth() {
        return networth;
    }

    /** Registers a callback for every recorded event, also while BI is off. Must not block. */
    public void addObserver(@NotNull BiConsumer<String, Double> observer) {
        observers.add(observer);
    }

    /** Totals of the current SkyBlock session, available whether BI is on or off. */
    public BiSessionCache cache() {
        return cache;
    }

    /** Backend reads for the dashboard (and the delete-my-data request). Null before {@link #init()}. */
    public @Nullable BiQueryService queries() {
        return queries;
    }

    /** Set once at startup by the dashboard feature, so the BI options can open it without depending on it. */
    public void setDashboardOpener(@NotNull java.util.function.Consumer<Boolean> opener) {
        this.dashboardOpener = opener;
    }

    /** {@link #openDashboardTab(String)}: the Patch radar tab (T087). */
    public static final String TAB_PATCH_RADAR = "patchradar";

    private @Nullable java.util.function.Consumer<String> dashboardTabOpener;

    /** Set once at startup by the dashboard feature: opens the dashboard on a tab by key. */
    public void setDashboardTabOpener(@NotNull java.util.function.Consumer<String> opener) {
        this.dashboardTabOpener = opener;
    }

    /** Opens the dashboard on the tab {@code key} (e.g. {@link #TAB_PATCH_RADAR}), for features outside it. */
    public void openDashboardTab(@NotNull String key) {
        if (dashboardTabOpener != null) {
            dashboardTabOpener.accept(key);
        }
    }

    /** Opens the BI dashboard; {@code confirmDelete} opens its delete-my-data confirmation. */
    public void openDashboard(boolean confirmDelete) {
        if (dashboardOpener != null) {
            dashboardOpener.accept(confirmDelete);
        }
    }

    /** Co-op share grants ({@code /bidev coop} sets the wanted grant directly). */
    BiCoopShare coopShare() {
        return coopShare;
    }

    /** Upload state for the options screen. */
    public BiStatus status() {
        return status;
    }

    /** "Retry Now" in the options: skip the backoff. */
    public void retryNow() {
        if (uploader != null) {
            uploader.retryNow();
        }
    }

    /** BI was turned on or off (seen by the session tracker on the client tick). */
    void onToggle(boolean enabled) {
        if (enabled) {
            capWarned = false;
        }
        if (uploader != null) {
            uploader.retryNow();
        }
    }

    /** On the queue thread, after a segment was closed: apply the size limit and wake the uploader. */
    private void onSegmentClosed() {
        applyQueueLimit();
        if (uploader != null) {
            uploader.wake();
        }
    }

    /** On the queue thread: drops the oldest segments while the queue is over {@code queueLimitMb}. */
    private void applyQueueLimit() {
        final BiQueue queue = this.queue;
        if (queue == null) {
            return;
        }
        final long limit = (long) (Math.max(1f, SkysensConfig.getInstance().biCategory.queueLimitMb) * 1024 * 1024);
        final int dropped = queue.enforceLimit(limit);
        if (dropped > 0) {
            if (!capLogged) {
                capLogged = true;
                LOGGER.warn("[SkySens] BI: upload queue over {} MB, dropped the {} oldest file(s)",
                        Math.round(limit / (1024.0 * 1024.0)), dropped);
            } else {
                LOGGER.debug("[SkySens] BI: upload queue over the limit, dropped {} file(s)", dropped);
            }
            if (!capWarned) {
                capWarned = true;
                capWarningPending = true; // shown on the next client tick with a player (chat needs one)
            }
        }
    }

    private void onTick(Minecraft client) {
        coopShare.onClientTick();
        // a new backend URL must not wait for the old URL's backoff; the uploader debounces typing itself
        final String url = SkysensConfig.getInstance().biCategory.backendUrl;
        if (!java.util.Objects.equals(url, lastBackendUrl)) {
            final boolean first = lastBackendUrl == null;
            lastBackendUrl = url;
            if (!first && uploader != null) {
                uploader.wake();
            }
        }
        if (capWarningPending && client.player != null) {
            capWarningPending = false;
            ClientUtil.sendPrefixed("§eBI upload queue is full (" + Math.round(SkysensConfig.getInstance().biCategory.queueLimitMb)
                    + " MB). The oldest events were dropped; that time will show as not tracked. See the BI options.");
        }
    }

    private void shutdown() {
        try {
            tracker.onShutdown();
        } catch (RuntimeException e) {
            LOGGER.warn("[SkySens] BI: could not end the session on shutdown", e);
        }
        networth.awaitIdle(NETWORTH_SHUTDOWN_MS); // its last reading goes to the queue before it closes
        final BiQueue queue = this.queue;
        if (queue != null) {
            queue.shutdown(SHUTDOWN_FLUSH_MS);
        }
        // the uploader was woken by the closed segment and may still send it; it is a daemon thread, so the game
        // never waits for it. A batch cut off here is sent again next time (event ids make that safe).
    }

    /**
     * The local Minecraft account; its queue directory. Known before any backend login. Null only while the game is
     * still starting: mod initialisation runs inside the {@code Minecraft} constructor, and the uploader thread
     * started there can ask before the user is set.
     */
    static @Nullable UUID account() {
        final Minecraft minecraft = Minecraft.getInstance();
        final net.minecraft.client.User user = minecraft == null ? null : minecraft.getUser();
        return user == null ? null : user.getProfileId();
    }
}
