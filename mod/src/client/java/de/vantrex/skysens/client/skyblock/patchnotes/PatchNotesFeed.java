package de.vantrex.skysens.client.skyblock.patchnotes;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import de.vantrex.skysens.client.backend.BackendClient;
import de.vantrex.skysens.client.backend.BackendHttpException;
import de.vantrex.skysens.client.backend.SkysensBackend;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.PatchNoteDto;
import de.vantrex.skysens.shared.bi.api.PatchNotePush;
import de.vantrex.skysens.shared.bi.api.PatchNotesResponse;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The patch notes the backend found on the SkyBlock alpha and patch notes forums (T087, public
 * {@code GET /public/patch-notes}, no login), shared by the patch radar alert and the dashboard's Patch radar tab.
 * Never asks the forum itself.
 *
 * <p>{@link #request(long)} asks the backend on {@code SkysensBackend}'s worker thread with {@code If-None-Match};
 * at most one request at a time, at most every {@link #MIN_GAP_MS} (a minute after a failure). A note the backend
 * pushes ({@link #pushed}) is added at once. The notes are published as an immutable {@link Snapshot};
 * {@link Snapshot#version()} changes only when they did. Kept in memory only.
 */
public final class PatchNotesFeed {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final Gson GSON = new Gson();
    private static final PatchNotesFeed INSTANCE = new PatchNotesFeed();

    /** Notes asked for: the dashboard lists them, the alert compares them with the last seen. */
    static final int LIMIT = 50;
    static final long MIN_GAP_MS = 30_000L;
    static final long RETRY_MS = 60_000L;

    /**
     * What the backend answered last.
     *
     * @param notes     newest first
     * @param itemNames item id -> display name
     * @param checkedAt when the backend last confirmed them (epoch millis)
     * @param version   changes whenever the notes change
     */
    public record Snapshot(@NotNull List<PatchNoteDto> notes, @NotNull Map<String, String> itemNames, long checkedAt,
                           int version) {
    }

    private final AtomicBoolean inFlight = new AtomicBoolean();
    private volatile @Nullable Snapshot snapshot;
    private volatile @Nullable String problem;
    private volatile long nextAllowedAt;
    // worker thread only
    private @Nullable String etag;
    // guarded by this
    private int version;

    private PatchNotesFeed() {
    }

    public static PatchNotesFeed getInstance() {
        return INSTANCE;
    }

    /** The last answer, or {@code null} before the first one. */
    public @Nullable Snapshot snapshot() {
        return snapshot;
    }

    /** Why the last request failed, or {@code null} if it worked (or none was made yet). */
    public @Nullable String problem() {
        return problem;
    }

    /** Whether a request is running. */
    public boolean loading() {
        return inFlight.get();
    }

    /**
     * Asks the backend for the newest notes, unless a request is running or the last one was too recent. Never
     * blocks.
     */
    public void request(long now) {
        if (now < nextAllowedAt || !inFlight.compareAndSet(false, true)) {
            return;
        }
        nextAllowedAt = now + MIN_GAP_MS;
        try {
            SkysensBackend.getInstance().executor().execute(this::fetch);
        } catch (RejectedExecutionException e) {
            inFlight.set(false);
        }
    }

    /** Asks the backend now (unless a request is running), e.g. after the push channel (re)connected. */
    public void requestNow() {
        nextAllowedAt = 0;
        request(System.currentTimeMillis());
    }

    /** One request (worker thread). */
    private void fetch() {
        try {
            final SkysensBackend backend = SkysensBackend.getInstance();
            final String origin = backend.origin();
            final BackendClient.PublicResponse<PatchNotesResponse> response = backend.client().getPublic(origin,
                    ApiPaths.PUBLIC_PATCH_NOTES + "?" + QueryParams.LIMIT + "=" + LIMIT, etag,
                    PatchNotesResponse.class);
            final long now = System.currentTimeMillis();
            final PatchNotesResponse parsed = response.body();
            synchronized (this) {
                final Snapshot current = snapshot;
                if (parsed != null) {
                    if (parsed.notes() == null) {
                        throw new JsonParseException("empty answer");
                    }
                    version++;
                    snapshot = new Snapshot(List.copyOf(parsed.notes()),
                            parsed.itemNames() == null ? Map.of() : Map.copyOf(parsed.itemNames()), now, version);
                } else if (current != null) {
                    snapshot = new Snapshot(current.notes(), current.itemNames(), now, current.version());
                }
            }
            etag = response.etag();
            if (problem != null) {
                LOGGER.info("Patch radar: patch notes load again");
            }
            problem = null;
        } catch (IOException | RuntimeException e) {
            nextAllowedAt = System.currentTimeMillis() + RETRY_MS;
            final String text = e instanceof BackendHttpException http ? http.getMessage()
                    : e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            if (problem == null) {
                LOGGER.warn("Patch radar: patch notes failed to load ({})", text);
            }
            problem = text;
        } finally {
            inFlight.set(false);
        }
    }

    /**
     * A note the backend pushed: replaces the one with the same id or goes first. Before the first answer it is the
     * only note known; the next request brings the rest.
     */
    public synchronized void pushed(@NotNull PatchNotePush push) {
        if (push.note() == null) {
            return;
        }
        final Snapshot current = snapshot;
        final List<PatchNoteDto> notes = new ArrayList<>();
        notes.add(push.note());
        final Map<String, String> names = new HashMap<>();
        if (current != null) {
            for (PatchNoteDto note : current.notes()) {
                if (note.id() != push.note().id()) {
                    notes.add(note);
                }
            }
            names.putAll(current.itemNames());
        }
        notes.sort((a, b) -> Long.compare(b.publishedAt(), a.publishedAt()));
        if (push.itemNames() != null) {
            names.putAll(push.itemNames());
        }
        version++;
        snapshot = new Snapshot(List.copyOf(notes.subList(0, Math.min(LIMIT, notes.size()))), Map.copyOf(names),
                current == null ? System.currentTimeMillis() : current.checkedAt(), version);
    }
}
