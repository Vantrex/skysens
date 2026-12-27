package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.backend.SkysensBackend;
import de.vantrex.skysens.client.bi.networth.NetworthDiff;
import de.vantrex.skysens.client.bi.networth.NetworthInputs;
import de.vantrex.skysens.client.bi.networth.NetworthReading;
import de.vantrex.skysens.client.bi.networth.SentState;
import de.vantrex.skysens.client.bi.networth.SentStateFile;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.skyblock.event.NetworthSnapshotChangedEvent;
import de.vantrex.skysens.client.skyblock.networth.NetworthSnapshotStore;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.event.EventSources;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import de.vantrex.skysens.shared.networth.calculator.ProfileNetworthCalculator;
import de.vantrex.skysens.shared.networth.model.NetworthResult;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Networth readings (design T074 section 3, docs/architecture/networth.md#recorder): values the snapshot store with the
 * engine and records category totals, containers and item changes as {@code networth.*} events.
 * <ul>
 *     <li><b>When</b> (client thread, checked every second while BI tracks a session): after a store change
 *     ({@link NetworthSnapshotChangedEvent}) once nothing changed for {@link #DEBOUNCE_MS}, at most once per
 *     {@link #MIN_INTERVAL_MS}; every {@link #DRIFT_MS} for price drift; right after a session starts (new profile
 *     included); and once more before {@code session.end} ({@link #beforeSessionEnd()}).</li>
 *     <li><b>Where</b>: the client thread only takes an immutable copy of the store ({@link NetworthSnapshotStore#view()})
 *     and the session's ids. Prices, the four engine runs, the diff, the queueing and the sent set all run on the
 *     daemon thread "SkySens Networth", one reading after another. Events go straight to the upload queue
 *     ({@link BiRecorder#enqueue}), never into {@link BiSessionCache}.</li>
 *     <li><b>Prices</b> are downloaded on {@code SkysensBackend}'s worker thread ({@link NetworthPriceFeed}); a
 *     reading without them (first start, nothing cached) is retried a minute later.</li>
 *     <li><b>Sent set</b> per account and profile in {@code config/skysens/networth/<account>/<profile>.sent.json.gz}
 *     ({@link SentStateFile}), written after the reading's events were queued.</li>
 *     <li><b>Gaps</b>: when the upload queue dropped segments ({@link BiQueue#droppedSegments()}) the time is kept in
 *     {@code config/skysens/networth/queue-gap.txt}; every profile's next item list is then a full list.</li>
 * </ul>
 */
final class NetworthRecorder {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    static final long DEBOUNCE_MS = 10_000L;
    static final long MIN_INTERVAL_MS = 60_000L;
    static final long DRIFT_MS = 15 * 60_000L;
    private static final long PRICE_REFRESH_S = 30L;
    private static final String GAP_FILE = "queue-gap.txt";

    private final BiRecorder recorder;
    private final BiSessionTracker tracker;
    private final ScheduledExecutorService thread;
    private final Path root = FabricLoader.getInstance().getConfigDir().resolve("skysens").resolve("networth");
    /** Refreshed on {@code SkysensBackend}'s worker, read by the readings. */
    private final NetworthPriceFeed prices = new NetworthPriceFeed(root);
    private @Nullable BiQueue queue;

    // client thread
    private boolean pendingChange;
    private long lastChangeAt;
    private long lastReadingAt;
    private int tickCounter;
    private final AtomicBoolean inFlight = new AtomicBoolean();
    /** Set by the networth thread when a reading had to wait for prices. */
    private volatile boolean retry;
    /** Whether a tracked session runs: prices are only refreshed then. */
    private volatile boolean active;

    // networth thread
    private @Nullable UUID stateAccount;
    private @Nullable String stateProfile;
    private @Nullable SentState state;
    private long seenDrops;
    private long gapAt = -1;
    private final Set<String> loggedProblems = new HashSet<>();

    /** What a reading needs from the client thread. */
    private record Context(@NotNull UUID account, @NotNull UUID session, @NotNull String origin, long at,
                           @NotNull NetworthSnapshotStore.View view) {
    }

    NetworthRecorder(@NotNull BiRecorder recorder, @NotNull BiSessionTracker tracker) {
        this.recorder = recorder;
        this.tracker = tracker;
        final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            final Thread t = new Thread(runnable, "SkySens Networth");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        executor.setRemoveOnCancelPolicy(true);
        this.thread = executor;
    }

    /** Called from {@link BiRecorder#init()}. */
    void start(@NotNull BiQueue queue) {
        this.queue = queue;
        EventListenerRegistry.REGISTRY.registerListener(event -> {
            pendingChange = true;
            lastChangeAt = System.currentTimeMillis();
        }, NetworthSnapshotChangedEvent.class);
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        thread.scheduleWithFixedDelay(this::maintain, 5, PRICE_REFRESH_S, TimeUnit.SECONDS);
        // downloads on the backend worker, so a slow one never holds up a reading (the session's last one above all)
        SkysensBackend.getInstance().executor().scheduleWithFixedDelay(this::refreshPrices, 5, PRICE_REFRESH_S,
                TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------------ client thread

    private void tick() {
        if (++tickCounter < 20) {
            return;
        }
        tickCounter = 0;
        final boolean tracking = tracker.isTracking();
        if (tracking != active) {
            active = tracking;
            if (tracking) {
                SkysensBackend.getInstance().executor().execute(this::refreshPrices); // now, not in up to 30 s
            }
        }
        if (!tracking || inFlight.get()) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (retry) {
            retry = false;
            pendingChange = true; // prices were missing: try again once the minimum interval passed
        }
        if (now - lastReadingAt < MIN_INTERVAL_MS) {
            return;
        }
        final boolean changed = pendingChange && now - lastChangeAt >= DEBOUNCE_MS;
        if (!changed && now - lastReadingAt < DRIFT_MS) {
            return;
        }
        final Context context = context(now);
        if (context == null) {
            return; // store not loaded yet (profile unknown or loading)
        }
        pendingChange = false;
        lastReadingAt = now;
        inFlight.set(true);
        submit(context, false);
    }

    /**
     * The tracked session is about to end (quit, BI off, profile switch, shutdown): one last reading of the store
     * as it is now, before the store is turned off. Client thread, while still tracking.
     */
    void beforeSessionEnd() {
        final Context context = context(System.currentTimeMillis());
        pendingChange = false;
        lastReadingAt = 0; // the next session reads right away
        if (context != null) {
            submit(context, true);
        }
    }

    private @Nullable Context context(long now) {
        final UUID account = BiRecorder.account();
        final UUID session = tracker.sessionId();
        if (account == null || session == null) {
            return null;
        }
        final NetworthSnapshotStore.View view = NetworthSnapshotStore.getInstance().view();
        if (view == null || !view.account().equals(account) || !EventValidator.isUuid(view.profileId())) {
            return null;
        }
        String origin;
        try {
            origin = SkysensBackend.getInstance().origin();
        } catch (IllegalArgumentException e) {
            origin = "";
        }
        return new Context(account, session, origin, now, view);
    }

    private void submit(Context context, boolean last) {
        try {
            thread.execute(() -> {
                try {
                    final boolean waited = !read(context, last);
                    if (waited && !last) {
                        retry = true;
                    }
                } catch (RuntimeException e) {
                    logOnce("reading", "[SkySens] Networth: reading failed", e);
                } finally {
                    if (!last) {
                        inFlight.set(false);
                    }
                }
            });
        } catch (RejectedExecutionException e) {
            inFlight.set(false);
        }
    }

    /** Waits up to {@code timeoutMs} for the readings queued so far (game closing, before the queue closes). */
    void awaitIdle(long timeoutMs) {
        try {
            thread.submit(() -> { }).get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RejectedExecutionException e) {
            LOGGER.warn("[SkySens] Networth: the last reading was not finished before the game closed");
        }
    }

    /**
     * "Delete my data": forgets what was sent for this account (the files go with the store's directory, see
     * {@link NetworthSnapshotStore#deleteAccount}); the next reading is a full list. Any thread.
     */
    void onDataDeleted(@NotNull UUID account) {
        thread.execute(() -> {
            if (account.equals(stateAccount)) {
                state = null;
                stateAccount = null;
                stateProfile = null;
            }
            final Path dir = root.resolve(account.toString().toLowerCase(Locale.ROOT));
            if (!Files.isDirectory(dir)) {
                return;
            }
            try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*" + SentStateFile.SUFFIX)) {
                for (final Path file : files) {
                    Files.deleteIfExists(file);
                }
            } catch (IOException e) {
                LOGGER.warn("[SkySens] Networth: could not delete the sent item lists in {}: {}", dir, e.toString());
            }
        });
    }

    // ------------------------------------------------------------------ networth thread

    /** The queue gap check; every 30 s, so a gap is noted even without readings. */
    private void maintain() {
        try {
            checkQueueGap(System.currentTimeMillis());
        } catch (RuntimeException e) {
            logOnce("maintain", "[SkySens] Networth: queue gap check failed", e);
        }
    }

    /** Backend worker thread: fetches the prices that are due, only while a session is tracked. */
    private void refreshPrices() {
        try {
            if (active) {
                prices.refresh(System.currentTimeMillis());
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[SkySens] Networth: price refresh failed", e);
        }
    }

    /**
     * One reading.
     *
     * @return false if it had to wait for prices
     */
    private boolean read(Context context, boolean last) {
        checkQueueGap(context.at());
        final Optional<NetworthPriceFeed.Books> books = prices.books(context.at());
        if (books.isEmpty()) {
            return false;
        }
        final NetworthSnapshotStore.View view = context.view();
        final NetworthInputs.Prepared prepared = NetworthInputs.prepare(context.account(), view.containers(),
                view.scalars());
        final ProfileNetworthCalculator calculator = new ProfileNetworthCalculator(books.get().catalog());
        final NetworthResult bo = calculator.calculate(prepared.input(), books.get().buyOrder(), false);
        final NetworthResult ib = calculator.calculate(prepared.input(), books.get().instaBuy(), false);
        final NetworthResult ncBo = calculator.calculate(prepared.input(), books.get().buyOrder(), true);
        final NetworthResult ncIb = calculator.calculate(prepared.input(), books.get().instaBuy(), true);
        final NetworthReading reading = NetworthReading.of(prepared, bo, ib, ncBo, ncIb);

        final SentState previous = sentState(context.account(), view.profileId());
        final NetworthDiff.Plan plan = NetworthDiff.plan(previous, reading, !view.containers().isEmpty(),
                context.at(), context.origin(), gapAt());
        if (plan.events().isEmpty()) {
            return true;
        }
        final List<EventDto> events = new ArrayList<>(plan.events().size());
        for (final NetworthDiff.Draft draft : plan.events()) {
            final EventDto dto = new EventDto(UUID.randomUUID().toString(), draft.type(), draft.kind().name(),
                    context.at(), null, view.profileId(), context.session().toString(), null, null, draft.key(),
                    draft.amount(), draft.coins(), EventSources.SKYSENS,
                    draft.attributes().isEmpty() ? null : draft.attributes());
            final Optional<String> problem = EventValidator.validate(dto);
            if (problem.isPresent()) {
                if (EventTypes.NETWORTH_ITEM.equals(dto.type()) || EventTypes.NETWORTH_READING.equals(dto.type())) {
                    // a missing item event would leave the backend's item set wrong without a gap: send nothing
                    logOnce("invalid", "[SkySens] Networth: not recording a reading, invalid " + dto.type() + " event: "
                            + problem.get(), null);
                    return true;
                }
                logOnce("invalid " + dto.type(), "[SkySens] Networth: skipping an invalid " + dto.type() + " event: "
                        + problem.get(), null);
                continue;
            }
            events.add(dto);
        }
        if (!recorder.enqueue(context.account(), events)) {
            return true;
        }
        state = plan.next();
        try {
            SentStateFile.write(sentFile(context.account(), view.profileId()), plan.next());
        } catch (IOException e) {
            LOGGER.warn("[SkySens] Networth: could not save the sent item list: {}", e.toString());
        }
        if (plan.full()) {
            LOGGER.info("[SkySens] Networth: queued a full item list ({} items){}", plan.changes(),
                    last ? " before the session ended" : "");
        }
        return true;
    }

    private SentState sentState(UUID account, String profileId) {
        if (state == null || !account.equals(stateAccount) || !profileId.equals(stateProfile)) {
            state = SentStateFile.read(sentFile(account, profileId));
            stateAccount = account;
            stateProfile = profileId;
        }
        return state;
    }

    private Path sentFile(UUID account, String profileId) {
        return root.resolve(account.toString().toLowerCase(Locale.ROOT))
                .resolve(profileId.toLowerCase(Locale.ROOT) + SentStateFile.SUFFIX);
    }

    /** The last time queue segments were dropped (epoch millis, 0 if never), from {@code queue-gap.txt}. */
    private long gapAt() {
        if (gapAt < 0) {
            gapAt = 0;
            final Path file = root.resolve(GAP_FILE);
            try {
                if (Files.isRegularFile(file)) {
                    gapAt = Long.parseLong(Files.readString(file, StandardCharsets.UTF_8).trim());
                }
            } catch (IOException | NumberFormatException e) {
                gapAt = System.currentTimeMillis(); // unreadable: assume a gap, a full list is the safe side
            }
        }
        return gapAt;
    }

    /** Notes a queue gap when the queue dropped segments since the last check. */
    private void checkQueueGap(long now) {
        final BiQueue q = queue;
        if (q == null) {
            return;
        }
        final long drops = q.droppedSegments();
        if (drops == seenDrops) {
            return;
        }
        seenDrops = drops;
        gapAt();
        gapAt = now;
        try {
            Files.createDirectories(root);
            Files.writeString(root.resolve(GAP_FILE), Long.toString(now), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("[SkySens] Networth: could not note the upload queue gap: {}", e.toString());
        }
    }

    private void logOnce(String key, String message, @Nullable Throwable error) {
        if (loggedProblems.add(key)) {
            if (error != null) {
                LOGGER.warn(message, error);
            } else {
                LOGGER.warn(message);
            }
        }
    }
}
