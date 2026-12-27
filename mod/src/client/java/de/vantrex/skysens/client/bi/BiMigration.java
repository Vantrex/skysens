package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.backend.BackendClient;
import com.google.gson.Gson;
import de.vantrex.skysens.client.backend.BackendAuth.Session;
import de.vantrex.skysens.client.features.bazaar.BazaarSnapshotImport;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * One-time import of the history in the old local stores into the backend, after a successful login with BI on.
 * See {@code docs/architecture/bi.md#migration-of-existing-data}. The local files are only read, never changed.
 * <ul>
 *     <li>Each {@link LegacyImport} runs once per player. Done imports are remembered in
 *     {@code RepositoryRegistry.KEY_VALUE_REPOSITORY} under {@code bi.migrated.<playerUuid>}, as the comma-separated
 *     names of the imports the backend accepted. So an import added in a later version still runs, and one that
 *     failed is retried with the uploader's backoff.</li>
 *     <li>Event ids are deterministic ({@link #importEventId}), so a retry or a second install imports nothing
 *     twice.</li>
 *     <li>Imports are registered explicitly in {@link #IMPORTS}; the per-file mappings come with T007-T009.</li>
 * </ul>
 * Runs on the uploader thread; {@link LegacyImport#collect} and every access to the key-value repository run on the
 * client thread, because the repositories are not thread-safe.
 */
public final class BiMigration {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    /** Key prefix in the key-value repository. Persisted name, never rename. */
    public static final String DONE_KEY_PREFIX = "bi.migrated.";
    private static final int BATCH_SIZE = EventLimits.MAX_BATCH_EVENTS;
    private static final long COLLECT_TIMEOUT_S = 10;

    /** One legacy store's import. */
    public interface LegacyImport {

        /** Short, permanent id stored in the done flag, e.g. {@code "profit"}. Never rename one. */
        @NotNull String name();

        /**
         * The events to import. Called on the client thread. Use {@link #importEventId}, {@link #importSessionId},
         * {@code source = EventSources.IMPORT} and {@code profileId = null}.
         */
        @NotNull List<EventDto> collect(@NotNull UUID playerUuid);
    }

    /** Registered imports, in order. T007 (profit), T008 (bazaar) and T009 (activity) add theirs here. */
    private static final List<LegacyImport> IMPORTS = List.of(new ProfitLegacyImport(),
            new BazaarSnapshotImport(), new ActivityLegacyImport());

    private static final Gson GSON = new Gson();

    /** Imports finished in this run ({@code player|name}), until the client thread has stored the flag. */
    private final Set<String> doneThisRun = ConcurrentHashMap.newKeySet();

    /** Deterministic event id: name-based UUID (v3) of {@code "skysens-import|" + playerUuid + "|" + what}. */
    public static UUID importEventId(@NotNull UUID playerUuid, @NotNull String what) {
        return UUID.nameUUIDFromBytes(("skysens-import|" + playerUuid + "|" + what).getBytes(StandardCharsets.UTF_8));
    }

    /** The fixed session id of all imported events of a player. */
    public static UUID importSessionId(@NotNull UUID playerUuid) {
        return importEventId(playerUuid, "session");
    }

    /** Runs the pending imports of the session's player. Throws on a network error, like an upload. */
    void runIfNeeded(@NotNull Session session, @NotNull BackendClient client) throws IOException {
        if (IMPORTS.isEmpty()) {
            return;
        }
        final UUID player = session.playerUuid();
        final String key = DONE_KEY_PREFIX + player;
        final Set<String> done = onClientThread("reading the import state",
                () -> parseDone(RepositoryRegistry.KEY_VALUE_REPOSITORY.get(key)));
        for (LegacyImport legacyImport : IMPORTS) {
            if (done.contains(legacyImport.name()) || doneThisRun.contains(player + "|" + legacyImport.name())) {
                continue;
            }
            final List<EventDto> events = onClientThread("import " + legacyImport.name(),
                    () -> legacyImport.collect(player));
            for (int from = 0; from < events.size(); from += BATCH_SIZE) {
                final List<String> lines = new ArrayList<>();
                for (EventDto event : events.subList(from, Math.min(events.size(), from + BATCH_SIZE))) {
                    lines.add(GSON.toJson(event));
                }
                final IngestResult result = client.postEvents(session.origin(), session.token(),
                        BiUploader.batchJson(lines));
                final int rejected = result.rejected() == null ? 0 : result.rejected().size();
                if (rejected > 0) {
                    LOGGER.warn("[SkySens] BI import {}: the backend rejected {} event(s)", legacyImport.name(), rejected);
                }
            }
            done.add(legacyImport.name());
            doneThisRun.add(player + "|" + legacyImport.name());
            final String name = legacyImport.name();
            Minecraft.getInstance().execute(() -> {
                // merge with what is stored now, in case another import finished in between
                final Set<String> stored = parseDone(RepositoryRegistry.KEY_VALUE_REPOSITORY.get(key));
                stored.add(name);
                RepositoryRegistry.KEY_VALUE_REPOSITORY.put(key, String.join(",", stored));
                RepositoryRegistry.saveRepository(RepositoryRegistry.KEY_VALUE_REPOSITORY);
            });
            LOGGER.info("[SkySens] BI: imported {} ({} events)", legacyImport.name(), events.size());
        }
    }

    /** Runs {@code work} on the client thread (the repositories are not thread-safe) and waits for its result. */
    static <T> T onClientThread(String what, Supplier<T> work) throws IOException {
        final CompletableFuture<T> future = CompletableFuture.supplyAsync(work, Minecraft.getInstance());
        try {
            return future.get(COLLECT_TIMEOUT_S, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IOException(what + " failed: " + e, e);
        }
    }

    private static Set<String> parseDone(Object value) {
        final Set<String> done = new LinkedHashSet<>();
        if (value instanceof String text && !text.isBlank()) {
            Arrays.stream(text.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(done::add);
        }
        return done;
    }
}
