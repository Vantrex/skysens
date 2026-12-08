package de.vantrex.skysens.client.skyblock.networth;

import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.skyblock.event.NetworthSnapshotChangedEvent;
import de.vantrex.skysens.shared.bi.event.NetworthSources;
import lombok.Getter;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The local networth snapshot store: per Minecraft account and SkyBlock profile, the latest snapshot of every container
 * the player opened, with its "last seen" time, plus the purse. Kept in
 * {@code config/skysens/networth/<account uuid>/<profile id>.json.gz} ({@link SnapshotFile}); directory and file names
 * are persisted. Never uploaded.
 * <ul>
 *     <li><b>Only while BI tracks</b>: {@link #setEnabled(boolean)} is pushed by the BI session tracker. Disabled, the
 *     store is saved and dropped from memory and nothing is read; the file stays and is used again when BI comes back
 *     on.</li>
 *     <li>Loads and saves run on one background thread ("SkySens Networth Store"); saves are debounced
 *     ({@link #SAVE_DELAY_MS}), immediate on a profile switch, on disable and on quit.</li>
 *     <li>{@link #deleteAccount(UUID)} (BI "Delete my data") drops the account's store and deletes its directory.</li>
 * </ul>
 * Mutators are called on the client thread and fire {@link NetworthSnapshotChangedEvent} there; all state is guarded
 * by this object's monitor.
 */
public final class NetworthSnapshotStore {

    @Getter
    private static final NetworthSnapshotStore instance = new NetworthSnapshotStore();

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    static final long SAVE_DELAY_MS = 30_000L;
    private static final long SHUTDOWN_FLUSH_MS = 2_000L;

    private final ScheduledExecutorService io;
    private boolean enabled;
    private @Nullable Profile current;

    /**
     * What the store holds for one account and profile.
     *
     * @param containers the containers, uuid items counted once ({@link SnapshotDedupe})
     */
    public record View(@NotNull UUID account, @NotNull String profileId, @NotNull List<ContainerSnapshot> containers,
                       @NotNull List<ScalarReading> scalars) {
    }

    private static final class Profile {
        final UUID account;
        final String profileId;
        final Path file;
        final Map<String, ContainerSnapshot> containers = new LinkedHashMap<>();
        final Map<ContainerKind, ScalarReading> scalars = new EnumMap<>(ContainerKind.class);
        boolean loaded;
        boolean dirty;
        boolean saveScheduled;
        boolean deleted;

        Profile(UUID account, String profileId, Path file) {
            this.account = account;
            this.profileId = profileId;
            this.file = file;
        }

        boolean is(UUID account, String profileId) {
            return this.account.equals(account) && this.profileId.equals(profileId);
        }
    }

    private NetworthSnapshotStore() {
        final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            final Thread thread = new Thread(runnable, "SkySens Networth Store");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
        this.io = executor;
    }

    static Path root() {
        return FabricLoader.getInstance().getConfigDir().resolve("skysens").resolve("networth");
    }

    private static Path accountDir(UUID account) {
        return root().resolve(account.toString().toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ BI gate

    /** Turned on while BI tracks a session, off otherwise. Off saves and unloads the store. */
    public synchronized void setEnabled(boolean on) {
        if (on == this.enabled) {
            return;
        }
        this.enabled = on;
        if (!on && this.current != null) {
            this.saveNow(this.current);
            this.current = null;
        }
    }

    public synchronized boolean isEnabled() {
        return this.enabled;
    }

    /**
     * Selects the store of this account and profile (loading it in the background, saving the previous one) and tells
     * whether it is ready for readings. False while disabled or still loading.
     */
    public synchronized boolean ready(@NotNull UUID account, @NotNull String profileId) {
        if (!this.enabled) {
            return false;
        }
        final String profile = profileId.toLowerCase(Locale.ROOT);
        if (this.current == null || !this.current.is(account, profile)) {
            if (this.current != null) {
                this.saveNow(this.current);
            }
            final Profile next = new Profile(account, profile, accountDir(account).resolve(profile + ".json.gz"));
            this.current = next;
            this.io.execute(() -> this.load(next));
        }
        return this.current.loaded;
    }

    // ------------------------------------------------------------------ reads

    /** The stored snapshot of a container of the selected profile, null if none or not ready. */
    public synchronized @Nullable ContainerSnapshot get(@NotNull String key) {
        final Profile profile = this.readyProfile();
        return profile == null ? null : profile.containers.get(key);
    }

    /** A copy of the selected profile's store with uuid items counted once; null if disabled or not loaded. */
    public synchronized @Nullable View view() {
        final Profile profile = this.readyProfile();
        if (profile == null) {
            return null;
        }
        return new View(profile.account, profile.profileId,
                SnapshotDedupe.dedupe(new ArrayList<>(profile.containers.values())),
                List.copyOf(profile.scalars.values()));
    }

    // ------------------------------------------------------------------ writes (client thread)

    /**
     * Stores a container reading of the selected profile. Same items as before: only its "last seen" moves (saved for
     * menu readings; for the inventory and armor, which are read all the time, only in memory until the next change).
     */
    public void put(@NotNull ContainerSnapshot snapshot) {
        final boolean changed;
        synchronized (this) {
            final Profile profile = this.readyProfile();
            if (profile == null) {
                return;
            }
            final ContainerSnapshot old = profile.containers.put(snapshot.key(), snapshot);
            changed = old == null || !old.items().equals(snapshot.items());
            if (changed || NetworthSources.MENU.equals(snapshot.source())) {
                this.markDirty(profile);
            }
        }
        if (changed) {
            EventListenerRegistry.REGISTRY.fireEvent(new NetworthSnapshotChangedEvent(snapshot.key(), snapshot.kind()));
        }
    }

    /** Stores a coin amount (purse). Fires the change event only if the value changed. */
    public void putScalar(@NotNull ScalarReading reading) {
        final boolean changed;
        synchronized (this) {
            final Profile profile = this.readyProfile();
            if (profile == null) {
                return;
            }
            final ScalarReading old = profile.scalars.put(reading.kind(), reading);
            changed = old == null || old.value() != reading.value();
            if (changed) {
                this.markDirty(profile);
            }
        }
        if (changed) {
            EventListenerRegistry.REGISTRY.fireEvent(new NetworthSnapshotChangedEvent(reading.kind().name(), reading.kind()));
        }
    }

    /** The stored coin amount of the selected profile, null if none or not ready. */
    public synchronized @Nullable ScalarReading scalar(@NotNull ContainerKind kind) {
        final Profile profile = this.readyProfile();
        return profile == null ? null : profile.scalars.get(kind);
    }

    /**
     * Removes the stored pages {@code prefix + n} with n above {@code pages} (a pets or accessory bag menu now has fewer
     * pages: their items moved to the remaining pages or are gone).
     */
    public void dropPagesBeyond(@NotNull String prefix, int pages) {
        final List<ContainerSnapshot> removed = new ArrayList<>();
        synchronized (this) {
            final Profile profile = this.readyProfile();
            if (profile == null) {
                return;
            }
            profile.containers.entrySet().removeIf(entry -> {
                final String key = entry.getKey();
                if (!key.startsWith(prefix)) {
                    return false;
                }
                final String page = key.substring(prefix.length());
                if (page.isEmpty() || !page.chars().allMatch(Character::isDigit) || Integer.parseInt(page) <= pages) {
                    return false;
                }
                removed.add(entry.getValue());
                return true;
            });
            if (!removed.isEmpty()) {
                this.markDirty(profile);
            }
        }
        removed.forEach(snapshot -> EventListenerRegistry.REGISTRY.fireEvent(
                new NetworthSnapshotChangedEvent(snapshot.key(), snapshot.kind())));
    }

    /**
     * Applies a sack chat delta to the sack item with a menu baseline: {@code sackName} as in chat ("Mining Sack"),
     * {@code itemName} the item's name. Ignored without a baseline, or if the sack's menu was read inside the chat
     * message's window ({@code windowStart}), because the menu count may already include it. The "last seen" time stays
     * the menu's; the source becomes {@link NetworthSources#CHAT_DELTA}.
     *
     * @return true if a sack changed
     */
    public boolean applySackDelta(@NotNull String sackName, @NotNull String itemName, long delta, long windowStart) {
        ContainerSnapshot changedSack = null;
        synchronized (this) {
            final Profile profile = this.readyProfile();
            if (profile == null || delta == 0) {
                return false;
            }
            for (final ContainerSnapshot sack : profile.containers.values()) {
                if (sack.kind() != ContainerKind.SACK || sack.readAt() >= windowStart
                        || !(sack.title().equals(sackName) || sack.title().endsWith(" " + sackName))) {
                    continue;
                }
                final List<ItemSnapshot> items = new ArrayList<>(sack.items());
                for (int i = 0; i < items.size(); i++) {
                    final ItemSnapshot item = items.get(i);
                    if (item.name().equals(itemName)) {
                        items.set(i, item.withCount(Math.max(0, item.count() + delta)));
                        changedSack = new ContainerSnapshot(sack.key(), sack.kind(), sack.title(), items, sack.readAt(),
                                NetworthSources.CHAT_DELTA);
                        break;
                    }
                }
                if (changedSack != null) {
                    profile.containers.put(changedSack.key(), changedSack);
                    this.markDirty(profile);
                    break;
                }
            }
        }
        if (changedSack != null) {
            EventListenerRegistry.REGISTRY.fireEvent(new NetworthSnapshotChangedEvent(changedSack.key(), changedSack.kind()));
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ delete, shutdown

    /**
     * Deletes everything stored for this account (BI "Delete my data"): drops it from memory, cancels its pending save
     * and deletes {@code config/skysens/networth/<account>/} on the store thread, after any write already running.
     * Any thread.
     */
    public void deleteAccount(@NotNull UUID account) {
        synchronized (this) {
            if (this.current != null && this.current.account.equals(account)) {
                this.current.deleted = true;
                this.current = null;
            }
        }
        final Path dir = accountDir(account);
        this.io.execute(() -> {
            try {
                deleteTree(dir);
            } catch (IOException e) {
                LOGGER.warn("[SkySens] Networth: could not delete the local snapshot store {}: {}", dir, e.toString());
            }
        });
    }

    /**
     * Saves pending changes and waits a moment for the writes queued so far (game closing; also a save queued by
     * turning BI off on shutdown).
     */
    public void flushOnShutdown() {
        synchronized (this) {
            if (this.current != null) {
                this.saveNow(this.current);
            }
        }
        try {
            this.io.submit(() -> { }).get(SHUTDOWN_FLUSH_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            LOGGER.warn("[SkySens] Networth: the snapshot store was not saved in time on shutdown");
        }
    }

    // ------------------------------------------------------------------ plumbing

    private @Nullable Profile readyProfile() {
        final Profile profile = this.current;
        return this.enabled && profile != null && profile.loaded ? profile : null;
    }

    private void markDirty(Profile profile) {
        profile.dirty = true;
        if (!profile.saveScheduled) {
            profile.saveScheduled = true;
            this.io.schedule(() -> this.save(profile), SAVE_DELAY_MS, TimeUnit.MILLISECONDS);
        }
    }

    private void saveNow(Profile profile) {
        this.io.execute(() -> this.save(profile));
    }

    /** Store thread. */
    private void load(Profile profile) {
        final SnapshotFile file = SnapshotFile.read(profile.file);
        synchronized (this) {
            if (profile.deleted) {
                return;
            }
            for (final ContainerSnapshot container : file.containers()) {
                profile.containers.putIfAbsent(container.key(), container);
            }
            for (final ScalarReading scalar : file.scalars()) {
                profile.scalars.putIfAbsent(scalar.kind(), scalar);
            }
            profile.loaded = true;
        }
    }

    /** Store thread. */
    private void save(Profile profile) {
        final SnapshotFile copy;
        synchronized (this) {
            profile.saveScheduled = false;
            if (profile.deleted || !profile.dirty || !profile.loaded) {
                return;
            }
            profile.dirty = false;
            copy = new SnapshotFile(SnapshotFile.VERSION, new ArrayList<>(profile.containers.values()),
                    new ArrayList<>(profile.scalars.values()));
        }
        try {
            copy.write(profile.file);
        } catch (IOException e) {
            LOGGER.warn("[SkySens] Networth: could not save the snapshot store: {}", e.toString());
            synchronized (this) {
                if (!profile.deleted) {
                    this.markDirty(profile);
                }
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public @NotNull FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult postVisitDirectory(@NotNull Path directory, @Nullable IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
