package de.vantrex.skysens.backend.progress.application.service;

import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.common.ratelimit.RateLimiter;
import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.progress.application.port.in.DeleteSkyblockProgressUseCase;
import de.vantrex.skysens.backend.progress.application.port.in.GetSkyblockProgressUseCase;
import de.vantrex.skysens.backend.progress.application.port.in.HypixelStatusQuery;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi.ProfilesResult;
import de.vantrex.skysens.backend.progress.application.port.out.ProgressStore;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.HypixelAvailability;
import de.vantrex.skysens.backend.progress.domain.HypixelGate;
import de.vantrex.skysens.backend.progress.domain.ProgressCalculator;
import de.vantrex.skysens.backend.progress.domain.RateLimitInfo;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.backend.progress.domain.StoredProgress;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.ProfileProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressStatus;
import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Collections and crafted minions from the Hypixel API, on demand and current state only (see
 * {@code docs/architecture/bi.md#collections-and-minions}).
 *
 * <p>A request never waits for Hypixel: it answers with the stored fetch and, when that is older than
 * {@code min-refresh}, puts the player in the queue. One worker ({@link #work()}) takes players from the queue as
 * the {@link HypixelGate} budget allows, one request at a time. A player is in the queue or being fetched at most once
 * (single flight); the queue is bounded, beyond it the request gets 429.
 */
@Service
public class SkyblockProgressService implements GetSkyblockProgressUseCase, DeleteSkyblockProgressUseCase,
        HypixelStatusQuery {

    private static final Logger LOG = LoggerFactory.getLogger(SkyblockProgressService.class);
    /** Shortest retry time given to the mod while a fetch is pending. */
    static final int MIN_RETRY_SECONDS = 2;
    /** Retry of the collection/minion lists after a failed load. */
    static final long CATALOG_RETRY_MILLIS = 60_000;

    private final HypixelApi api;
    private final ProgressStore store;
    private final CoopGrantQuery grants;
    private final PlayerNamesQuery names;
    private final Clock clock;
    private final HypixelProperties properties;
    private final HypixelGate gate;
    private final RateLimiter playerLimiter;

    /** Guards the queue, the in-flight and discard sets and the failures. */
    private final Object lock = new Object();
    private final SequencedSet<UUID> queue = new LinkedHashSet<>();
    private final Set<UUID> inFlight = new HashSet<>();
    /** Players whose data was deleted while their fetch ran: the result is not stored. */
    private final Set<UUID> discard = new HashSet<>();
    /** Players whose last fetch Hypixel refused (400, 422): no new fetch before the time. */
    private final Map<UUID, Long> failedUntil = new HashMap<>();

    private volatile Catalogs catalogs = Catalogs.EMPTY;
    private volatile long catalogsLoadedAt = -1;
    private volatile long catalogsRetryAt;

    SkyblockProgressService(HypixelApi api, ProgressStore store, CoopGrantQuery grants, PlayerNamesQuery names,
            Clock clock, HypixelProperties properties) {
        this.api = api;
        this.store = store;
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
                && now < stored.get().fetchedAt().toEpochMilli() + properties.minRefresh().toMillis();

        String status;
        String reason = null;
        Integer retryAfter = null;
        if (!api.configured()) {
            status = SkyblockProgressStatus.UNAVAILABLE;
            reason = SkyblockProgressStatus.REASON_DISABLED;
        } else if (fresh) {
            status = SkyblockProgressStatus.FRESH;
        } else {
            Pending pending = request(player, now);
            retryAfter = pending.retryAfterSeconds();
            if (pending.unavailableReason() != null) {
                status = SkyblockProgressStatus.UNAVAILABLE;
                reason = pending.unavailableReason();
            } else {
                status = stored.isPresent() ? SkyblockProgressStatus.REFRESHING : SkyblockProgressStatus.QUEUED;
            }
        }

        ProfileProgressDto progress = null;
        Long fetchedAt = null;
        Long nextRefreshAt = null;
        if (stored.isPresent()) {
            StoredProgress data = stored.get();
            fetchedAt = data.fetchedAt().toEpochMilli();
            nextRefreshAt = fetchedAt + properties.minRefresh().toMillis();
            Optional<SkyblockProfile> profile = data.profile(profileId);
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

    /** Puts the player in the queue unless they are in it or being fetched. */
    private Pending request(UUID player, long now) {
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
            if (position < 0) {
                if (queue.size() >= properties.queueSize()) {
                    throw new ApiException(ApiException.Status.TOO_MANY_REQUESTS, ApiErrorCodes.RATE_LIMITED,
                            "Too many players are waiting for Hypixel, try again later",
                            seconds(gate.waitMillis(now) + (long) queue.size() * gate.millisPerRequest()));
                }
                queue.addLast(player);
                position = queue.size();
            }
            int retry = seconds(gate.waitMillis(now) + (long) position * gate.millisPerRequest());
            return new Pending(availability == HypixelAvailability.DOWN ? SkyblockProgressStatus.REASON_DOWN : null,
                    retry);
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

    private static int seconds(long millis) {
        return (int) Math.max(MIN_RETRY_SECONDS, Math.min(Integer.MAX_VALUE, (millis + 999) / 1000));
    }

    @Override
    public void delete(UUID player) {
        synchronized (lock) {
            queue.remove(player);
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

    private void loadCatalogsIfDue() {
        long now = clock.millis();
        boolean due = catalogsLoadedAt < 0 || now - catalogsLoadedAt >= properties.resourcesTtl().toMillis();
        if (!due || now < catalogsRetryAt) {
            return;
        }
        try {
            catalogs = api.catalogs();
            catalogsLoadedAt = now;
        } catch (HypixelApi.HypixelUnavailableException e) {
            catalogsRetryAt = now + CATALOG_RETRY_MILLIS;
            LOG.warn("Hypixel collection/minion lists not loaded: {}", e.getMessage());
        }
    }

    /** Fetches the first queued player; false when nothing was fetched (queue empty or no budget). */
    private boolean fetchNext() {
        UUID player;
        synchronized (lock) {
            if (queue.isEmpty() || !gate.tryAcquire(clock.millis())) {
                return false;
            }
            player = queue.removeFirst();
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
                    if (!deleted) {
                        // Under the lock, so a delete either comes before (discard) or after (deletes the row).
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
                    LOG.warn("Hypixel refused a profiles request with HTTP {}", rejected.status());
                }
            }
        }
    }

    /** Puts a player whose fetch didn't happen back at the front. Call with the lock held. */
    private void requeue(UUID player, boolean deleted) {
        if (!deleted) {
            queue.addFirst(player);
        }
    }

    /** Deletes data nobody read within the retention, and forgets expired limits and failures. */
    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
    public void cleanup() {
        int deleted = store.deleteUnreadBefore(clock.instant().minus(properties.retention()));
        if (deleted > 0) {
            LOG.info("Deleted {} unread SkyBlock progress rows", deleted);
        }
        playerLimiter.purgeExpired();
        long now = clock.millis();
        synchronized (lock) {
            failedUntil.values().removeIf(until -> until <= now);
        }
    }
}
