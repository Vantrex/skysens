package de.vantrex.skysens.backend.progress.application.service;

import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.common.ratelimit.RateLimiter;
import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.progress.application.port.in.DeleteSkyblockProgressUseCase;
import de.vantrex.skysens.backend.progress.application.port.in.FetchHypixelDataUseCase;
import de.vantrex.skysens.backend.progress.application.port.in.GetSkyblockProgressUseCase;
import de.vantrex.skysens.backend.progress.application.port.in.HypixelStatusQuery;
import de.vantrex.skysens.backend.progress.application.port.out.CatalogStore;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi.ProfilesResult;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi.TreeResult;
import de.vantrex.skysens.backend.progress.application.port.out.ProgressStore;
import de.vantrex.skysens.backend.progress.domain.CachedProfile;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.HypixelAvailability;
import de.vantrex.skysens.backend.progress.domain.HypixelFetch;
import de.vantrex.skysens.backend.progress.domain.HypixelGate;
import de.vantrex.skysens.backend.progress.domain.ProgressCalculator;
import de.vantrex.skysens.backend.progress.domain.RateLimitInfo;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.backend.progress.domain.StoredCatalogs;
import de.vantrex.skysens.backend.progress.domain.StoredProgress;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.ProfileProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Collections and crafted minions from the Hypixel API, on demand and current state only (see
 * {@code docs/architecture/bi.md#collections-and-minions}).
 *
 * <p>Caching, strictly (every rule is a test in {@code SkyblockProgressServiceTest}):
 * <ol>
 *     <li>A player's stored fetch younger than {@code min-refresh} is answered as it is: no Hypixel request, whatever
 *     profile is asked for (an unknown one is 404 until the next refresh).</li>
 *     <li>A profile fetched by any of its members within {@code min-refresh} is reused for every other member who asks
 *     for that profile ({@code skyblock_profile_cache}): no request of their own.</li>
 *     <li>Single flight: a player is queued or being fetched at most once, and a member asking for a profile that a
 *     queued or running fetch will return waits for that fetch instead of queueing another one.</li>
 *     <li>Negative results (no SkyBlock profile, Collections API off on the selected profile) are reused for the
 *     shorter {@code negative-refresh}; a request Hypixel refused (400, 422) blocks that player for
 *     {@code error-retry}.</li>
 *     <li>The collection and minion lists are loaded at most once per {@code resources-ttl}, also across restarts
 *     ({@code hypixel_resource_cache}).</li>
 * </ol>
 *
 * <p>A request never waits for Hypixel: it answers with the stored data and, when it must be fetched, puts the player
 * in the queue. One worker ({@link #work()}) takes players from the queue as the {@link HypixelGate} budget allows,
 * one request at a time. The queue is bounded, beyond it the request gets 429.
 */
@Service
public class SkyblockProgressService implements GetSkyblockProgressUseCase, DeleteSkyblockProgressUseCase,
        HypixelStatusQuery, FetchHypixelDataUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(SkyblockProgressService.class);
    /** Shortest retry time given to the mod while a fetch is pending. */
    static final int MIN_RETRY_SECONDS = 2;
    /** Retry of the collection/minion lists after a failed load. */
    static final long CATALOG_RETRY_MILLIS = 60_000;

    private final HypixelApi api;
    private final ProgressStore store;
    private final CatalogStore catalogStore;
    private final CoopGrantQuery grants;
    private final PlayerNamesQuery names;
    private final Clock clock;
    private final HypixelProperties properties;
    private final HypixelGate gate;
    private final RateLimiter playerLimiter;

    /** Guards the queue, the in-flight and discard sets, the covered profiles and the failures. */
    private final Object lock = new Object();
    private final SequencedSet<UUID> queue = new LinkedHashSet<>();
    private final Set<UUID> inFlight = new HashSet<>();
    /**
     * Per queued or running player: the profiles their fetch is expected to return (their known profiles and the one
     * they asked for). Other members asking for one of these wait for that fetch.
     */
    private final Map<UUID, Set<UUID>> covers = new HashMap<>();
    /**
     * Queued players who only asked for specific profiles (a player who asked without a profile is not here: they
     * need their own fetch to know which profile is selected). If another member's fetch caches all of them first,
     * the queued fetch is skipped.
     */
    private final Map<UUID, Set<UUID>> askedProfiles = new HashMap<>();
    /** Players whose data was deleted while their fetch ran: the result is not stored. */
    private final Set<UUID> discard = new HashSet<>();
    /** Players whose last fetch Hypixel refused (400, 422): no new fetch before the time. */
    private final Map<UUID, Long> failedUntil = new HashMap<>();

    private volatile Catalogs catalogs = Catalogs.EMPTY;
    /** Epoch millis the current lists were loaded from Hypixel, -1 before the first load (or database read). */
    private volatile long catalogsLoadedAt = -1;
    private volatile long catalogsRetryAt;
    private volatile boolean catalogsReadFromStore;

    SkyblockProgressService(HypixelApi api, ProgressStore store, CatalogStore catalogStore, CoopGrantQuery grants,
            PlayerNamesQuery names, Clock clock, HypixelProperties properties) {
        this.api = api;
        this.store = store;
        this.catalogStore = catalogStore;
        this.grants = grants;
        this.names = names;
        this.clock = clock;
        this.properties = properties;
        this.gate = new HypixelGate(properties.rateLimitRequests(), properties.rateLimitWindow().toMillis(),
                properties.budgetShare(), properties.keyInvalidPause().toMillis());
        this.playerLimiter = new RateLimiter(clock, properties.playerWindow());
        if (!api.configured()) {
            LOG.info("No Hypixel API key (SKYSENS_HYPIXEL_API_KEY): collections and minions are off");
        }
    }

    @Override
    public SkyblockProgressDto progress(UUID player, UUID profileId) {
        playerLimiter.acquire("progress:" + player, properties.playerRequests());
        long now = clock.millis();
        Optional<StoredProgress> stored = store.read(player, clock.instant());
        boolean fresh = stored.isPresent()
                && isFresh(stored.get().fetchedAt(), stored.get().negativeFor(player), now);

        if (!api.configured()) {
            return answer(player, profileId, stored.orElse(null), false, SkyblockProgressStatus.UNAVAILABLE,
                    SkyblockProgressStatus.REASON_DISABLED, null);
        }
        if (fresh) {
            return answer(player, profileId, stored.get(), true, SkyblockProgressStatus.FRESH, null, null);
        }
        if (profileId != null) {
            // Rule 2: another member fetched this profile within the refresh interval.
            Optional<CachedProfile> cached = freshCachedProfile(player, profileId, now);
            if (cached.isPresent()) {
                return fromCachedProfile(player, stored.orElse(null), cached.get());
            }
        }
        Pending pending = request(player, profileId, stored.orElse(null), now);
        String status;
        if (pending.unavailableReason() != null) {
            status = SkyblockProgressStatus.UNAVAILABLE;
        } else {
            status = stored.isPresent() ? SkyblockProgressStatus.REFRESHING : SkyblockProgressStatus.QUEUED;
        }
        return answer(player, profileId, stored.orElse(null), false, status, pending.unavailableReason(),
                pending.retryAfterSeconds());
    }

    private boolean isFresh(Instant fetchedAt, boolean negative, long now) {
        long ttl = (negative ? properties.negativeRefresh() : properties.minRefresh()).toMillis();
        return now < fetchedAt.toEpochMilli() + ttl;
    }

    /** {@code profileId} as another member's fetch cached it, if fresh and if the player is a member of it. */
    private Optional<CachedProfile> freshCachedProfile(UUID player, UUID profileId, long now) {
        return store.cachedProfile(profileId)
                .filter(c -> c.profile().hasMember(player))
                .filter(c -> isFresh(c.fetchedAt(), c.profile().negativeFor(player), now));
    }

    private SkyblockProgressDto fromCachedProfile(UUID player, StoredProgress stored, CachedProfile cached) {
        ProfileProgressDto progress = ProgressCalculator.progress(cached.profile(), player,
                sharingMembers(player, cached.profile()), catalogs);
        // "selected" in the cached copy is the fetching member's selection; the player's own is only in their row.
        Boolean selected = stored == null ? null : stored.profile(cached.profile().profileId())
                .map(SkyblockProfile::selected).orElse(null);
        progress = new ProfileProgressDto(progress.profileId(), progress.profileName(), selected, progress.gameMode(),
                progress.members(), progress.collectionsApiEnabled(), progress.membersWithoutCollectionsApi(),
                progress.collections(), progress.minions());
        long fetchedAt = cached.fetchedAt().toEpochMilli();
        return new SkyblockProgressDto(SkyblockProgressStatus.FRESH, null, fetchedAt,
                fetchedAt + properties.minRefresh().toMillis(), null, progress);
    }

    /**
     * The answer from the player's own stored fetch.
     *
     * @param fresh whether that fetch is within its refresh interval: then a missing profile is 404
     */
    private SkyblockProgressDto answer(UUID player, UUID profileId, StoredProgress stored, boolean fresh,
            String status, String reason, Integer retryAfter) {
        ProfileProgressDto progress = null;
        Long fetchedAt = null;
        Long nextRefreshAt = null;
        if (stored != null) {
            fetchedAt = stored.fetchedAt().toEpochMilli();
            boolean negative = stored.negativeFor(player);
            nextRefreshAt = fetchedAt + (negative ? properties.negativeRefresh() : properties.minRefresh()).toMillis();
            Optional<SkyblockProfile> profile = stored.profile(profileId);
            if (profile.isPresent()) {
                progress = ProgressCalculator.progress(profile.get(), player, sharingMembers(player, profile.get()),
                        catalogs);
            } else if (fresh) {
                throw new ApiException(ApiException.Status.NOT_FOUND, ApiErrorCodes.NOT_FOUND, profileId == null
                        ? "Hypixel knows no SkyBlock profile of yours (new profiles appear with the next refresh)"
                        : "Hypixel doesn't list you on that profile (new profiles appear with the next refresh)");
            }
        }
        return new SkyblockProgressDto(status, reason, fetchedAt, nextRefreshAt, retryAfter, progress);
    }

    /** The other members of {@code profile} who share it with {@code player}, with their names (may be null). */
    private Map<UUID, String> sharingMembers(UUID player, SkyblockProfile profile) {
        Set<UUID> members = new HashSet<>();
        profile.members().forEach(m -> members.add(m.uuid()));
        members.remove(player);
        if (members.isEmpty()) {
            return Map.of();
        }
        List<UUID> sharing = grants.ownersSharingWith(player, profile.profileId()).stream()
                .filter(members::contains).toList();
        if (sharing.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> known = names.names(sharing);
        Map<UUID, String> result = new HashMap<>();
        sharing.forEach(uuid -> result.put(uuid, known.get(uuid)));
        return result;
    }

    /** A queued (or running) fetch: when to ask again, and why it can't happen now if it can't. */
    private record Pending(String unavailableReason, int retryAfterSeconds) {
    }

    /**
     * Makes sure a fetch is pending that answers the request: the player's own (queued unless already queued or
     * running), or another member's that returns the asked profile (rule 3).
     */
    private Pending request(UUID player, UUID profileId, StoredProgress stored, long now) {
        synchronized (lock) {
            HypixelAvailability availability = gate.availability(now);
            if (availability == HypixelAvailability.KEY_INVALID) {
                return new Pending(SkyblockProgressStatus.REASON_KEY_INVALID, seconds(gate.waitMillis(now)));
            }
            Long failed = failedUntil.get(player);
            if (failed != null && now < failed) {
                return new Pending(SkyblockProgressStatus.REASON_ERROR, seconds(failed - now));
            }
            int position = position(player);
            if (position < 0 && profileId != null) {
                position = positionOfFetchCovering(profileId);
            }
            if (position < 0) {
                if (queue.size() >= properties.queueSize()) {
                    throw new ApiException(ApiException.Status.TOO_MANY_REQUESTS, ApiErrorCodes.RATE_LIMITED,
                            "Too many players are waiting for Hypixel, try again later",
                            seconds(gate.waitMillis(now) + (long) queue.size() * gate.millisPerRequest()));
                }
                queue.addLast(player);
                position = queue.size();
            }
            if (queue.contains(player) || inFlight.contains(player)) {
                remember(player, profileId, stored);
            }
            int retry = seconds(gate.waitMillis(now) + (long) position * gate.millisPerRequest());
            return new Pending(availability == HypixelAvailability.DOWN ? SkyblockProgressStatus.REASON_DOWN : null,
                    retry);
        }
    }

    /** Records which profiles the player's pending fetch covers and which they asked for. Call with the lock held. */
    private void remember(UUID player, UUID profileId, StoredProgress stored) {
        Set<UUID> covered = covers.computeIfAbsent(player, k -> new HashSet<>());
        if (stored != null) {
            stored.profiles().forEach(p -> covered.add(p.profileId()));
        }
        if (profileId == null) {
            askedProfiles.put(player, null); // needs its own fetch: only that tells the selected profile
        } else {
            covered.add(profileId);
            if (!askedProfiles.containsKey(player)) {
                askedProfiles.put(player, new HashSet<>());
            }
            Set<UUID> asked = askedProfiles.get(player);
            if (asked != null) {
                asked.add(profileId);
            }
        }
    }

    /** 0 = being fetched, n = n-th in the queue, -1 = neither. Call with the lock held. */
    private int position(UUID player) {
        if (inFlight.contains(player)) {
            return 0;
        }
        int index = 1;
        for (UUID queued : queue) {
            if (queued.equals(player)) {
                return index;
            }
            index++;
        }
        return -1;
    }

    /** Position of a running or queued fetch expected to return {@code profileId}, or -1. Lock held. */
    private int positionOfFetchCovering(UUID profileId) {
        int best = -1;
        for (Map.Entry<UUID, Set<UUID>> entry : covers.entrySet()) {
            if (entry.getValue().contains(profileId)) {
                int position = position(entry.getKey());
                if (position >= 0 && (best < 0 || position < best)) {
                    best = position;
                }
            }
        }
        return best;
    }

    private static int seconds(long millis) {
        return (int) Math.max(MIN_RETRY_SECONDS, Math.min(Integer.MAX_VALUE, (millis + 999) / 1000));
    }

    @Override
    public void delete(UUID player) {
        synchronized (lock) {
            queue.remove(player);
            covers.remove(player);
            askedProfiles.remove(player);
            failedUntil.remove(player);
            if (inFlight.contains(player)) {
                discard.add(player);
            }
        }
        store.delete(player);
    }

    @Override
    public HypixelAvailability hypixelAvailability() {
        return api.configured() ? gate.availability(clock.millis()) : HypixelAvailability.DISABLED;
    }

    @Override
    public HypixelFetch profiles(UUID player) {
        return keyed(() -> api.profilesTree(player));
    }

    @Override
    public HypixelFetch museum(UUID profileId) {
        return keyed(() -> api.museumTree(profileId));
    }

    /**
     * One keyed request for another feature, now or not at all: it takes a request from the same {@link HypixelGate}
     * as the worker, and its answer moves the gate the same way (headers, 429, 403, errors).
     */
    private HypixelFetch keyed(Supplier<TreeResult> call) {
        if (!api.configured()) {
            return new HypixelFetch.Unavailable(HypixelAvailability.DISABLED, 0);
        }
        long now = clock.millis();
        if (!gate.tryAcquire(now)) {
            HypixelAvailability availability = gate.availability(now);
            return new HypixelFetch.Unavailable(availability == HypixelAvailability.OK
                    ? HypixelAvailability.THROTTLED : availability, seconds(gate.waitMillis(now)));
        }
        TreeResult result;
        try {
            result = call.get();
        } catch (RuntimeException e) {
            result = new TreeResult.Failed(new ProfilesResult.Unreachable(e.getClass().getSimpleName(),
                    RateLimitInfo.NONE));
        }
        now = clock.millis();
        gate.onHeaders(now, result.rateLimit());
        if (result instanceof TreeResult.Ok ok) {
            gate.onSuccess();
            return new HypixelFetch.Ok(ok.body());
        }
        ProfilesResult failure = ((TreeResult.Failed) result).failure();
        switch (failure) {
            case ProfilesResult.Throttled throttled -> {
                gate.onThrottled(now, throttled.rateLimit());
                LOG.info("Hypixel throttles the API key{}; fetches pause", throttled.global() ? " (global)" : "");
                return new HypixelFetch.Unavailable(HypixelAvailability.THROTTLED, seconds(gate.waitMillis(now)));
            }
            case ProfilesResult.KeyInvalid keyInvalid -> {
                gate.onKeyInvalid(now);
                LOG.warn("Hypixel refused the API key (403); fetches pause for {}", properties.keyInvalidPause());
                return new HypixelFetch.Unavailable(HypixelAvailability.KEY_INVALID, seconds(gate.waitMillis(now)));
            }
            case ProfilesResult.Unreachable unreachable -> {
                gate.onUnreachable(now);
                LOG.warn("Hypixel API unreachable ({}); fetches pause", unreachable.reason());
                return new HypixelFetch.Unavailable(HypixelAvailability.DOWN, seconds(gate.waitMillis(now)));
            }
            case ProfilesResult.Rejected rejected -> {
                LOG.warn("Hypixel refused a request with HTTP {}", rejected.status());
                return new HypixelFetch.Rejected(rejected.status());
            }
            case ProfilesResult.Ok ignored -> throw new IllegalStateException("a failure is never Ok");
        }
    }

    /** The worker: loads the lists when due, then fetches queued players while the budget allows. */
    @Scheduled(initialDelayString = "PT5S", fixedDelayString = "PT1S")
    public void work() {
        if (!api.configured()) {
            return;
        }
        loadCatalogsIfDue();
        while (fetchNext()) {
            // one request per round, as long as there are players and budget
        }
    }

    /** Rule 5: the lists from the database if they are young enough, else from Hypixel (then stored). */
    private void loadCatalogsIfDue() {
        long now = clock.millis();
        if (!catalogsReadFromStore) {
            catalogsReadFromStore = true;
            try {
                Optional<StoredCatalogs> saved = catalogStore.load();
                if (saved.isPresent()) {
                    catalogs = saved.get().catalogs();
                    catalogsLoadedAt = saved.get().fetchedAt().toEpochMilli();
                }
            } catch (RuntimeException e) {
                LOG.warn("Stored Hypixel collection/minion lists not readable: {}", e.getClass().getSimpleName());
            }
        }
        boolean due = catalogsLoadedAt < 0 || now - catalogsLoadedAt >= properties.resourcesTtl().toMillis();
        if (!due || now < catalogsRetryAt) {
            return;
        }
        try {
            Catalogs loaded = api.catalogs();
            catalogs = loaded;
            catalogsLoadedAt = now;
            catalogStore.save(loaded, clock.instant());
        } catch (HypixelApi.HypixelUnavailableException e) {
            catalogsRetryAt = now + CATALOG_RETRY_MILLIS;
            LOG.warn("Hypixel collection/minion lists not loaded: {}", e.getMessage());
        }
    }

    /** Fetches the first queued player; false when nothing was fetched (queue empty or no budget). */
    private boolean fetchNext() {
        UUID player;
        Set<UUID> asked;
        synchronized (lock) {
            if (queue.isEmpty()) {
                return false;
            }
            player = queue.getFirst();
            asked = askedProfiles.get(player);
        }
        // Rule 2 also for the queue: everything the player asked for was cached by another member meanwhile.
        if (asked != null && !asked.isEmpty() && allCachedFor(player, asked)) {
            synchronized (lock) {
                if (queue.remove(player)) {
                    covers.remove(player);
                    askedProfiles.remove(player);
                }
            }
            return true;
        }
        synchronized (lock) {
            if (queue.isEmpty() || !queue.getFirst().equals(player) || !gate.tryAcquire(clock.millis())) {
                return false;
            }
            queue.removeFirst();
            inFlight.add(player);
        }
        ProfilesResult result;
        try {
            result = api.profiles(player);
        } catch (RuntimeException e) {
            result = new ProfilesResult.Unreachable(e.getClass().getSimpleName(), RateLimitInfo.NONE);
        }
        handle(player, result);
        return true;
    }

    private boolean allCachedFor(UUID player, Set<UUID> profileIds) {
        long now = clock.millis();
        return profileIds.stream().allMatch(id -> freshCachedProfile(player, id, now).isPresent());
    }

    private void handle(UUID player, ProfilesResult result) {
        long now = clock.millis();
        gate.onHeaders(now, result.rateLimit());
        synchronized (lock) {
            inFlight.remove(player);
            boolean deleted = discard.remove(player);
            switch (result) {
                case ProfilesResult.Ok ok -> {
                    gate.onSuccess();
                    failedUntil.remove(player);
                    forget(player);
                    if (!deleted) {
                        // Under the lock, so a delete either comes before (discard) or after (deletes the rows).
                        store.save(player, ok.profiles(), clock.instant());
                    }
                }
                case ProfilesResult.Throttled throttled -> {
                    gate.onThrottled(now, throttled.rateLimit());
                    requeue(player, deleted);
                    LOG.info("Hypixel throttles the API key{}; fetches pause", throttled.global() ? " (global)" : "");
                }
                case ProfilesResult.KeyInvalid keyInvalid -> {
                    gate.onKeyInvalid(now);
                    requeue(player, deleted);
                    LOG.warn("Hypixel refused the API key (403); fetches pause for {}", properties.keyInvalidPause());
                }
                case ProfilesResult.Unreachable unreachable -> {
                    gate.onUnreachable(now);
                    requeue(player, deleted);
                    LOG.warn("Hypixel API unreachable ({}); fetches pause", unreachable.reason());
                }
                case ProfilesResult.Rejected rejected -> {
                    failedUntil.put(player, now + properties.errorRetry().toMillis());
                    forget(player);
                    LOG.warn("Hypixel refused a profiles request with HTTP {}", rejected.status());
                }
            }
        }
    }

    /** Drops what was recorded for a pending fetch that is done. Lock held. */
    private void forget(UUID player) {
        covers.remove(player);
        askedProfiles.remove(player);
    }

    /** Puts a player whose fetch didn't happen back at the front. Lock held. */
    private void requeue(UUID player, boolean deleted) {
        if (deleted) {
            forget(player);
        } else {
            queue.addFirst(player);
        }
    }

    /**
     * Deletes data nobody read within the retention and cached profiles past the refresh interval (nobody may reuse
     * them any more), and forgets expired limits and failures.
     */
    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
    public void cleanup() {
        Instant now = clock.instant();
        int deleted = store.deleteUnreadBefore(now.minus(properties.retention()));
        if (deleted > 0) {
            LOG.info("Deleted {} unread SkyBlock progress rows", deleted);
        }
        store.deleteProfilesFetchedBefore(now.minus(properties.minRefresh()));
        playerLimiter.purgeExpired();
        long millis = clock.millis();
        synchronized (lock) {
            failedUntil.values().removeIf(until -> until <= millis);
        }
    }
}
