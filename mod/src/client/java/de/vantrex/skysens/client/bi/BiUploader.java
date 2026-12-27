package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.backend.BackendAuth;
import de.vantrex.skysens.client.backend.BackendClient;
import de.vantrex.skysens.client.backend.BackendHttpException;
import de.vantrex.skysens.client.backend.BackendAuth.LoginException;
import de.vantrex.skysens.client.backend.BackendAuth.Session;
import de.vantrex.skysens.client.bi.config.BiCategory;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.skyblock.networth.NetworthSnapshotStore;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.DeleteResult;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.api.RejectedEvent;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * The single BI network thread ("SkySens BI Uploader", daemon). Logs in, then sends closed queue segments oldest
 * first, one segment per batch. Every network call of BI runs here, so the client thread never waits on the backend
 * or on Mojang. See {@code docs/architecture/bi.md#upload-queue}.
 * <ul>
 *     <li>Network error, timeout or 5xx: exponential backoff from {@link #MIN_BACKOFF_MS} to {@link #MAX_BACKOFF_MS}.
 *     A failure is logged once when it starts (or its text changes), then only at debug level; recovering is
 *     logged once. Nothing goes to chat; the state is shown in the BI options.</li>
 *     <li>401: log in again. 413: split the segment. 429: wait for {@code Retry-After} (login calls too).</li>
 *     <li>400 or 422: the backend can't read the batch and never will. The segment is split to find the unreadable
 *     event, which is dropped, so one bad line can't block the segments behind it. Other 4xx (403, 404: likely a
 *     wrong URL or a proxy) are retried and never drop anything.</li>
 *     <li>A login that Mojang refuses (not a transient error) waits {@link #MAX_BACKOFF_MS} before the next try.</li>
 *     <li>A segment is deleted once the result covers it ({@code accepted + duplicates + rejected}). Rejected
 *     events are dropped: retrying won't fix them.</li>
 * </ul>
 */
final class BiUploader {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");

    static final long MIN_BACKOFF_MS = 10_000L;
    static final long MAX_BACKOFF_MS = 10 * 60_000L;
    /** How long a changed backend URL must stay unchanged before it is used (the text field saves every key). */
    private static final long URL_SETTLE_MS = 2_000L;
    /** Idle wake-up, to refresh the queue size in the status line. */
    private static final long IDLE_MS = 15_000L;
    /** How long to wait for the Minecraft account while the game is still starting. */
    private static final long ACCOUNT_WAIT_MS = 1_000L;
    /** How long a delete waits for the queue thread to drop the account's segments. */
    private static final long QUEUE_PURGE_TIMEOUT_MS = 5_000L;

    private final BiQueue queue;
    private final BackendClient client;
    private final BackendAuth auth;
    private final BiStatus status;
    private final BiMigration migration;
    private final BiCoopShare coopShare;
    private final Supplier<UUID> account;
    private final Object signal = new Object();

    // uploader thread only
    private long backoffMs;
    private long nextAttemptAt;
    private @Nullable String usedOrigin;
    private @Nullable String seenUrl;
    private long seenUrlAt;
    private @Nullable String loggedProblem;
    private int unauthorizedInARow;

    // guarded by signal
    private boolean wakeRequested;
    /** A delete-my-data request waiting for this thread, see {@link #requestDelete()}. */
    private @Nullable CompletableFuture<Long> pendingDelete;

    BiUploader(@NotNull BiQueue queue, @NotNull BackendClient client, @NotNull BackendAuth auth,
               @NotNull BiStatus status, @NotNull BiMigration migration, @NotNull BiCoopShare coopShare,
               @NotNull Supplier<UUID> account) {
        this.queue = queue;
        this.client = client;
        this.auth = auth;
        this.status = status;
        this.migration = migration;
        this.coopShare = coopShare;
        this.account = account;
    }

    void start() {
        final Thread thread = new Thread(this::loop, "SkySens BI Uploader");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** Wakes the thread (segment closed, BI toggled). Keeps a running backoff. */
    void wake() {
        synchronized (signal) {
            wakeRequested = true;
            signal.notifyAll();
        }
    }

    /** Drops the backoff and tries right away ("Retry now" in the options). */
    void retryNow() {
        synchronized (signal) {
            wakeRequested = true;
            nextAttemptAt = 0;
            backoffMs = 0;
            signal.notifyAll();
        }
    }

    /**
     * Deletes the player's data on the backend ({@code DELETE /me/data}), then this account's local upload queue, so
     * nothing recorded before the delete is uploaded afterwards. Runs on this thread, between two uploads, so no
     * batch can be in flight while it runs. Works with BI off too (an explicit request of the player): it then logs
     * in once and forgets the token again. The future completes with the number of deleted events, or
     * exceptionally with an {@link IOException} whose message says what went wrong.
     * A second request while one is waiting gets the same future.
     */
    CompletableFuture<Long> requestDelete() {
        synchronized (signal) {
            if (pendingDelete == null) {
                pendingDelete = new CompletableFuture<>();
            }
            wakeRequested = true;
            signal.notifyAll();
            return pendingDelete;
        }
    }

    private void loop() {
        while (true) {
            long sleepMs;
            try {
                sleepMs = step();
            } catch (RuntimeException e) {
                // never let the thread die; a bug here must not stop recording
                logProblem("unexpected error: " + e, e);
                sleepMs = MAX_BACKOFF_MS;
            }
            if (sleepMs > 0) {
                synchronized (signal) {
                    if (!wakeRequested) {
                        try {
                            signal.wait(sleepMs);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                    wakeRequested = false;
                }
            }
        }
    }

    /** One unit of work. Returns how long to sleep before the next one (0 = continue at once). */
    private long step() {
        final UUID player = account.get();
        if (player == null) {
            return ACCOUNT_WAIT_MS;
        }
        refreshQueueSize(player);
        final CompletableFuture<Long> delete;
        synchronized (signal) {
            delete = pendingDelete;
            pendingDelete = null;
        }
        if (delete != null) {
            runDelete(player, delete);
            return 0;
        }
        final BiCategory config = SkysensConfig.getInstance().biCategory;
        if (!config.enabled) {
            // the login is shared with other features (shared player scale): BI off doesn't drop it
            status.state(BiStatus.State.OFF);
            return IDLE_MS;
        }
        final String url = Objects.requireNonNullElse(config.backendUrl, "");
        final long now = System.currentTimeMillis();
        if (!url.equals(seenUrl)) {
            seenUrl = url;
            seenUrlAt = now;
        }
        if (now - seenUrlAt < URL_SETTLE_MS) {
            return URL_SETTLE_MS - (now - seenUrlAt);
        }
        final String origin;
        try {
            origin = JoinHash.normaliseOrigin(url);
        } catch (IllegalArgumentException e) {
            status.state(BiStatus.State.INVALID_URL);
            auth.invalidate();
            usedOrigin = null;
            return IDLE_MS;
        }
        if (!origin.equals(usedOrigin)) {
            usedOrigin = origin; // a token for another origin is never valid() for this one
            synchronized (signal) {
                backoffMs = 0;
                nextAttemptAt = 0;
            }
            status.error(null);
        }
        final long waitMs;
        synchronized (signal) {
            waitMs = nextAttemptAt - now;
        }
        if (waitMs > 0) {
            return waitMs;
        }
        if (status.state() == BiStatus.State.OFF) {
            status.state(BiStatus.State.STARTING);
        }

        Session session = auth.valid(origin, player);
        if (session == null) {
            status.state(BiStatus.State.LOGGING_IN);
            try {
                session = auth.session(origin);
            } catch (BackendHttpException e) {
                return failed(true, "login: " + e.shortText(), null, retryAfterWait(e));
            } catch (IOException e) {
                return failed(true, "login: " + describe(e), e);
            } catch (LoginException e) {
                return failed(e.isTransient(), e.getMessage(), null);
            }
            LOGGER.info("[SkySens] BI: logged in to {} as {}", origin, session.playerName());
        }
        // also when another feature (shared player scale) logged in first
        status.loggedInAs(session.playerName());

        try {
            migration.runIfNeeded(session, client);
        } catch (IOException e) {
            return handleUploadError(e);
        }
        // co-op share grants: never throws, retries on its own; an upload error never stops a withdrawal
        coopShare.sync(session, client, auth);

        final List<Path> segments = queue.closedSegments(player);
        if (segments.isEmpty()) {
            recovered();
            status.state(BiStatus.State.UP_TO_DATE);
            return IDLE_MS;
        }
        status.state(BiStatus.State.UPLOADING);
        try {
            upload(session, segments.getFirst());
        } catch (IOException e) {
            return handleUploadError(e);
        }
        recovered();
        return 0;
    }

    private void runDelete(UUID player, CompletableFuture<Long> result) {
        final BiCategory config = SkysensConfig.getInstance().biCategory;
        try {
            final String origin = JoinHash.normaliseOrigin(Objects.requireNonNullElse(config.backendUrl, ""));
            Session session = auth.valid(origin, player);
            if (session == null) {
                session = auth.session(origin);
            }
            DeleteResult deleted;
            try {
                deleted = client.delete(origin, ApiPaths.ME_DATA, session.token(), DeleteResult.class);
            } catch (BackendHttpException e) {
                if (e.status() != 401) {
                    throw e;
                }
                auth.invalidate(session);
                session = auth.session(origin);
                deleted = client.delete(origin, ApiPaths.ME_DATA, session.token(), DeleteResult.class);
            }
            coopShare.onDataDeleted(player); // the backend dropped this account's share grants too
            final int purged = queue.purge(player, QUEUE_PURGE_TIMEOUT_MS);
            if (purged < 0) {
                LOGGER.warn("[SkySens] BI: the local upload queue could not be cleared in time; events recorded "
                        + "before the delete may be uploaded again");
            }
            NetworthSnapshotStore.getInstance().deleteAccount(player); // this account's local networth snapshots
            BiRecorder.getInstance().networth().onDataDeleted(player); // and what was sent: next list is full
            refreshQueueSize(player);
            final long count = deleted.deletedEvents() == null ? 0 : deleted.deletedEvents();
            LOGGER.info("[SkySens] BI: deleted {} event(s) on {} and {} local queue file(s)", count, origin,
                    Math.max(0, purged));
            result.complete(count);
        } catch (IOException | LoginException | IllegalArgumentException e) {
            final String problem = switch (e) {
                case BackendHttpException http -> http.shortText();
                case IOException io -> "backend unreachable, " + describe(io);
                case IllegalArgumentException bad -> "the backend URL is not a valid http(s) URL";
                default -> Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName());
            };
            LOGGER.warn("[SkySens] BI: deleting the data failed: {}", problem);
            result.completeExceptionally(new IOException(problem, e));
        } catch (RuntimeException e) {
            result.completeExceptionally(e);
            throw e;
        }
    }

    private void upload(Session session, Path segment) throws IOException {
        final List<String> events;
        try {
            events = BiQueue.readEvents(segment);
        } catch (IOException e) {
            LOGGER.warn("[SkySens] BI: could not read queue segment {} ({}), dropping it", segment.getFileName(),
                    e.toString());
            deleteOrFail(segment);
            return;
        }
        if (events.isEmpty()) {
            deleteOrFail(segment);
            return;
        }
        final String batch = batchJson(events);
        if ((events.size() > EventLimits.MAX_BATCH_EVENTS
                || batch.getBytes(StandardCharsets.UTF_8).length > EventLimits.MAX_BATCH_BYTES) && events.size() > 1) {
            split(segment, events);
            return;
        }
        final IngestResult result;
        try {
            result = client.postEvents(session.origin(), session.token(), batch);
        } catch (BackendHttpException e) {
            if (e.status() == 413) {
                if (events.size() > 1) {
                    split(segment, events);
                } else {
                    LOGGER.warn("[SkySens] BI: the backend refused a single event as too large, dropping it");
                    deleteOrFail(segment);
                }
                return;
            }
            if (e.status() == 400 || e.status() == 422) {
                if (events.size() > 1) {
                    LOGGER.warn("[SkySens] BI: the backend can't read {} ({}), splitting it to find the bad event",
                            segment.getFileName(), e.shortText());
                    split(segment, events);
                } else {
                    LOGGER.warn("[SkySens] BI: the backend can't read an event ({}), dropping it", e.shortText());
                    deleteOrFail(segment);
                }
                return;
            }
            throw e;
        }
        final int accepted = result.accepted() == null ? 0 : result.accepted();
        final int duplicates = result.duplicates() == null ? 0 : result.duplicates();
        final List<RejectedEvent> rejected = result.rejected() == null ? List.of() : result.rejected();
        if (accepted + duplicates + rejected.size() < events.size()) {
            throw new IOException("the backend confirmed only " + (accepted + duplicates + rejected.size())
                    + " of " + events.size() + " events");
        }
        if (!rejected.isEmpty()) {
            final RejectedEvent first = rejected.getFirst();
            LOGGER.warn("[SkySens] BI: the backend rejected {} event(s) of {}, e.g. {}: {}", rejected.size(),
                    segment.getFileName(), first.eventId(), first.reason());
        }
        deleteOrFail(segment);
        unauthorizedInARow = 0;
        status.uploaded(System.currentTimeMillis());
        LOGGER.debug("[SkySens] BI: uploaded {} ({} new, {} duplicates, {} rejected)", segment.getFileName(),
                accepted, duplicates, rejected.size());
    }

    /** A file that can't be deleted (e.g. locked by a virus scanner) must not make the loop spin: back off. */
    private void deleteOrFail(Path segment) throws IOException {
        if (!queue.delete(segment)) {
            throw new IOException("could not delete queue file " + segment.getFileName());
        }
    }

    private void split(Path segment, List<String> events) throws IOException {
        final int half = events.size() / 2;
        queue.split(segment, List.of(events.subList(0, half), events.subList(half, events.size())));
        LOGGER.debug("[SkySens] BI: split {} into two batches", segment.getFileName());
    }

    private long handleUploadError(IOException e) {
        if (e instanceof BackendHttpException http) {
            if (http.status() == 401) {
                auth.invalidate();
                // a fresh token that is refused again means something else is wrong: back off
                if (++unauthorizedInARow < 2) {
                    return 0;
                }
                return failed(true, http.shortText(), null);
            }
            return failed(true, http.shortText(), null, retryAfterWait(http));
        }
        return failed(true, describe(e), e);
    }

    /** The wait a 429 asks for with {@code Retry-After}, or -1 for the normal backoff. */
    private static long retryAfterWait(BackendHttpException http) {
        return http.status() == 429 && http.retryAfterMs() >= 0 ? Math.max(1_000L, http.retryAfterMs()) : -1;
    }

    private long failed(boolean transientFailure, String problem, @Nullable Throwable cause) {
        return failed(transientFailure, problem, cause, -1);
    }

    /** Records a failure, schedules the next attempt and returns how long to wait. */
    private long failed(boolean transientFailure, String problem, @Nullable Throwable cause, long fixedWaitMs) {
        final long wait;
        synchronized (signal) {
            if (fixedWaitMs >= 0) {
                wait = fixedWaitMs;
            } else if (!transientFailure) {
                backoffMs = MAX_BACKOFF_MS;
                wait = backoffMs;
            } else {
                backoffMs = backoffMs == 0 ? MIN_BACKOFF_MS : Math.min(MAX_BACKOFF_MS, backoffMs * 2);
                wait = backoffMs;
            }
            nextAttemptAt = System.currentTimeMillis() + wait;
        }
        status.state(transientFailure ? BiStatus.State.UNREACHABLE : BiStatus.State.LOGIN_FAILED);
        status.error(problem);
        status.nextRetryAt(System.currentTimeMillis() + wait);
        logProblem(problem, cause);
        return wait;
    }

    private void logProblem(String problem, @Nullable Throwable cause) {
        if (!problem.equals(loggedProblem)) {
            loggedProblem = problem;
            LOGGER.warn("[SkySens] BI: {} (retrying with backoff, further failures are logged at debug level)",
                    problem);
        } else {
            LOGGER.debug("[SkySens] BI: {}", problem, cause);
        }
    }

    private void recovered() {
        synchronized (signal) {
            backoffMs = 0;
            nextAttemptAt = 0;
        }
        status.nextRetryAt(0);
        if (loggedProblem != null) {
            LOGGER.info("[SkySens] BI: backend reachable again");
            loggedProblem = null;
            status.error(null);
        }
    }

    private void refreshQueueSize(UUID player) {
        final long[] size = queue.size(player);
        status.queue(size[0], (int) size[1]);
    }

    static String batchJson(List<String> events) {
        final StringBuilder json = new StringBuilder(64 + events.size() * 256)
                .append("{\"schemaVersion\":").append(EventLimits.SCHEMA_VERSION).append(",\"events\":[");
        for (int i = 0; i < events.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append(events.get(i));
        }
        return json.append("]}").toString();
    }

    private static String describe(IOException e) {
        if (e instanceof HttpTimeoutException) {
            return "timed out";
        }
        if (e instanceof ConnectException) {
            return "connection refused";
        }
        final String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }
}
