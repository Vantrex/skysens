package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.skyblock.event.ProfileChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.networth.NetworthSnapshotStore;
import de.vantrex.skysens.client.skyblock.player.AfkTracker;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.shared.bi.event.SessionReasons;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.UUID;

/**
 * Session markers and active time. See {@code docs/architecture/bi.md#tracked-and-not-tracked-periods}.
 * <ul>
 *     <li>A <b>game session</b> runs from joining SkyBlock to leaving it. It scopes {@link BiSessionCache}, whether BI
 *     is on or not.</li>
 *     <li>A <b>tracked session</b> is the part of it that is recorded for upload: from {@code session.start} to
 *     {@code session.end}. Each tracked session has its own {@code sessionId} with at most one start and one end:
 *     a new id starts on joining SkyBlock (reason {@code JOIN}) and on turning BI on while on SkyBlock
 *     ({@code BI_ON}); it ends on leaving SkyBlock ({@code QUIT}), turning BI off ({@code BI_OFF}) or closing the game
 *     ({@code SHUTDOWN}); a profile switch ends one and starts the next ({@code PROFILE}).</li>
 *     <li>{@code time.active} spans (key = island mode) hold the time on SkyBlock without being AFK. They are
 *     emitted every {@link #ACTIVE_FLUSH_MS}, on an island change and before the session ends.</li>
 * </ul>
 * Whether an event goes to the upload queue is {@link #isTracking()} at the moment it is recorded, so the last
 * events and the {@code session.end} written when BI is turned off are still queued. Client thread only.
 */
final class BiSessionTracker {

    /** A {@code time.active} span is emitted at least this often. */
    static final long ACTIVE_FLUSH_MS = 5 * 60_000L;
    /** A tick gap longer than this is a lag spike or a paused game, not play time. */
    private static final long MAX_TICK_GAP_MS = 1_000L;
    /** Shorter active time is not worth an event. */
    private static final long MIN_ACTIVE_MS = 1_000L;
    /** How long {@code session.start} waits for the profile name and id after it started. */
    static final long PROFILE_WAIT_MS = 60_000L;

    private final BiRecorder recorder;
    private final String modVersion = FabricLoader.getInstance().getModContainer("skysens")
            .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");

    private boolean onSkyBlock;
    private boolean tracking;
    private boolean lastEnabled;
    private @Nullable UUID sessionId;
    private long activeMs;
    private @Nullable String activeIsland;
    private long lastTickMs;
    private long lastFlushMs;
    /** Reason of a started tracked session whose {@code session.start} is not written yet (waiting for the profile). */
    private @Nullable String pendingStartReason;
    private long pendingStartAt;
    /**
     * The profile id of the running session, once Hypixel sent it. {@code ProfileService} forgets its id before the
     * quit and profile change listeners here run, so the events that end a session are stamped with this one.
     */
    private @Nullable String sessionProfileId;

    BiSessionTracker(@NotNull BiRecorder recorder) {
        this.recorder = recorder;
    }

    void register() {
        this.lastEnabled = enabled();
        // the join/quit events can come from the Mod API's packet handler: always handle them on the client thread
        EventListenerRegistry.REGISTRY.registerListener(event -> onClientThread(this::onJoin), SkyblockJoinEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> onClientThread(this::onQuit), SkyblockQuitEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> onClientThread(
                () -> onProfileChange(event.getOldProfile(), event.getNewProfile())), ProfileChangeEvent.class);
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
    }

    /** Whether recorded events go to the upload queue right now. */
    boolean isTracking() {
        return tracking;
    }

    /** The current session id, or null while not on SkyBlock. */
    @Nullable UUID sessionId() {
        return sessionId;
    }

    boolean isOnSkyBlock() {
        return onSkyBlock;
    }

    void onJoin() {
        if (onSkyBlock) {
            return;
        }
        onSkyBlock = true;
        recorder.cache().reset();
        sessionId = UUID.randomUUID();
        sessionProfileId = null;
        activeMs = 0;
        activeIsland = island();
        lastTickMs = System.currentTimeMillis();
        lastFlushMs = lastTickMs;
        if (enabled()) {
            start(SessionReasons.JOIN);
        }
    }

    void onQuit() {
        if (!onSkyBlock) {
            return;
        }
        flushActive();
        end(SessionReasons.QUIT);
        onSkyBlock = false;
        sessionId = null;
        sessionProfileId = null;
    }

    /**
     * The SkyBlock profile changed without leaving SkyBlock ({@code /profile}): the tracked session of the old profile
     * ends ({@code PROFILE}) and a new one starts ({@code PROFILE}) with a new id, so every {@code session.start}
     * names the profile of its session. The first profile seen after joining (unknown to known) is not a change.
     */
    void onProfileChange(@Nullable String oldProfile, @Nullable String newProfile) {
        if (!onSkyBlock || oldProfile == null || newProfile == null || oldProfile.equals(newProfile)) {
            return;
        }
        flushActive();
        if (tracking) {
            writeStart(true, oldProfile);
            end(SessionReasons.PROFILE);
            sessionId = UUID.randomUUID();
            sessionProfileId = null; // the new profile's id follows in chat
            start(SessionReasons.PROFILE);
        } else {
            sessionId = UUID.randomUUID();
            sessionProfileId = null;
        }
    }

    /** Game is closing: ends the tracked session. The queue is closed right after. */
    void onShutdown() {
        if (onSkyBlock) {
            flushActive();
        }
        end(SessionReasons.SHUTDOWN);
    }

    private void tick() {
        final long now = System.currentTimeMillis();
        final boolean enabled = enabled();
        if (enabled != lastEnabled) {
            lastEnabled = enabled;
            onToggle(enabled);
        }
        if (!onSkyBlock) {
            lastTickMs = now;
            return;
        }
        final String profileId = ProfileService.getInstance().getCurrentProfileId();
        if (profileId != null) {
            sessionProfileId = profileId;
        }
        writeStart(false, null);
        final String island = island();
        if (!Objects.equals(island, activeIsland)) {
            flushActive();
            activeIsland = island;
        }
        final long gap = now - lastTickMs;
        lastTickMs = now;
        if (gap > 0 && gap <= MAX_TICK_GAP_MS && !AfkTracker.getInstance().isAfk()) {
            activeMs += gap;
        }
        if (now - lastFlushMs >= ACTIVE_FLUSH_MS) {
            flushActive();
        }
    }

    private void onToggle(boolean enabled) {
        if (enabled) {
            if (onSkyBlock && !tracking) {
                // active time so far was not tracked: keep it in the session cache only
                flushActive();
                sessionId = UUID.randomUUID();
                start(SessionReasons.BI_ON);
            }
        } else if (tracking) {
            flushActive();
            end(SessionReasons.BI_OFF);
        }
        recorder.onToggle(enabled);
    }

    /**
     * Starts a tracked session. Its {@code session.start} carries the profile id and name (the backend takes the
     * profile name from it), but on joining SkyBlock Hypixel tells the profile only a moment later. So the marker is
     * written once both are known, at the latest after {@link #PROFILE_WAIT_MS} or when the session ends, always
     * with the start time as {@code occurredAt}. Events recorded meanwhile are queued as usual.
     */
    private void start(String reason) {
        tracking = true;
        NetworthSnapshotStore.getInstance().setEnabled(true); // the networth readers run only while BI tracks
        pendingStartReason = reason;
        pendingStartAt = System.currentTimeMillis();
        writeStart(false, null);
    }

    /**
     * Writes the pending {@code session.start} once the profile is known, or now if {@code force}.
     *
     * @param profileName the session's profile name if it is no longer the current one (profile just changed)
     */
    private void writeStart(boolean force, @Nullable String profileName) {
        final String reason = pendingStartReason;
        if (reason == null) {
            return;
        }
        final ProfileService profiles = ProfileService.getInstance();
        final String name = profileName != null ? profileName : profiles.getCurrentProfile();
        final boolean known = name != null && (profiles.getCurrentProfileId() != null || sessionProfileId != null);
        if (!force && !known && System.currentTimeMillis() - pendingStartAt < PROFILE_WAIT_MS) {
            return;
        }
        pendingStartReason = null;
        recorder.record(BiEvent.mark(EventTypes.SESSION_START)
                .profileId(sessionProfileId)
                .occurredAt(pendingStartAt)
                .attribute(AttributeKeys.MOD_VERSION, modVersion)
                .attribute(AttributeKeys.REASON, reason)
                .attribute(AttributeKeys.PROFILE_NAME,
                        name != null && name.length() <= EventLimits.MAX_PROFILE_NAME_LENGTH ? name : null));
    }

    private void end(String reason) {
        if (!tracking) {
            return;
        }
        writeStart(true, null);
        try {
            recorder.networth().beforeSessionEnd(); // last networth reading while the store is still on
        } catch (RuntimeException e) {
            LoggerFactory.getLogger("skysens").warn("[SkySens] Networth: no reading at session end", e);
        }
        recorder.record(BiEvent.mark(EventTypes.SESSION_END)
                .profileId(sessionProfileId)
                .attribute(AttributeKeys.MOD_VERSION, modVersion)
                .attribute(AttributeKeys.REASON, reason));
        tracking = false;
        NetworthSnapshotStore.getInstance().setEnabled(false);
    }

    private void flushActive() {
        lastFlushMs = System.currentTimeMillis();
        if (activeMs >= MIN_ACTIVE_MS) {
            // the span is about the island and profile it was spent on, which may no longer be the current ones
            recorder.record(BiEvent.span(EventTypes.TIME_ACTIVE, activeMs).key(activeIsland).island(activeIsland)
                    .profileId(sessionProfileId));
        }
        activeMs = 0;
    }

    private static void onClientThread(Runnable action) {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isSameThread()) {
            action.run();
        } else {
            minecraft.execute(action);
        }
    }

    private static @Nullable String island() {
        return LocationService.getInstance().getCurrentMode();
    }

    private static boolean enabled() {
        return SkysensConfig.getInstance().biCategory.enabled;
    }
}
