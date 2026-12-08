package de.vantrex.skysens.backend.networth.application.service;

import de.vantrex.skysens.backend.common.ratelimit.RateLimiter;
import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.networth.application.port.in.HypixelNetworthUseCase;
import de.vantrex.skysens.backend.networth.application.port.out.BazaarSource;
import de.vantrex.skysens.backend.networth.application.port.out.PriceFeedReader;
import de.vantrex.skysens.backend.networth.domain.api.ApiProfileMapper;
import de.vantrex.skysens.backend.networth.domain.api.ApiProfileMapper.MemberInput;
import de.vantrex.skysens.backend.networth.domain.api.ApiValuation;
import de.vantrex.skysens.backend.networth.domain.api.ApiValuation.MemberValues;
import de.vantrex.skysens.backend.networth.domain.api.BazaarQuotes;
import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.prices.application.port.in.PriceFeedQuery;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import de.vantrex.skysens.backend.progress.application.port.in.FetchHypixelDataUseCase;
import de.vantrex.skysens.backend.progress.application.port.in.HypixelStatusQuery;
import de.vantrex.skysens.backend.progress.domain.HypixelAvailability;
import de.vantrex.skysens.backend.progress.domain.HypixelFetch;
import de.vantrex.skysens.shared.bi.api.NetworthApi;
import de.vantrex.skysens.shared.bi.api.NetworthApiMemberDto;
import de.vantrex.skysens.shared.bi.api.NetworthApiResponse;
import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;
import de.vantrex.skysens.shared.networth.calculator.ProfileNetworthCalculator;
import de.vantrex.skysens.shared.networth.catalog.CatalogItems;
import de.vantrex.skysens.shared.networth.price.NetworthPriceBook;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The Networth (API) view (T085): a profile's networth computed now from Hypixel's profile API with the shared
 * SkyHelper port and the backend's price feeds, see {@code docs/architecture/networth.md#networth-api-view-t085}.
 *
 * <ul>
 *     <li><b>Nothing is stored.</b> Hypixel's answer is valued and dropped; only the computed numbers stay in memory for
 *     {@code ttl} (2 minutes), and nothing of them is logged (Hypixel's API policy: no history from API data).</li>
 *     <li><b>Shared key budget.</b> The requests go through progress's {@link FetchHypixelDataUseCase}, the same gate as
 *     collections and minions; profiles first, then the museum (skipped when the budget has no second request).</li>
 *     <li><b>One fetch per profile.</b> Computed values are kept per profile with its members, so co-op members reuse
 *     one fetch; a member is answered only if Hypixel lists them on it. A running fetch is shared (single flight).</li>
 *     <li><b>Never waits for Hypixel.</b> The first request starts the fetch on a small pool and answers
 *     {@code PENDING}; the mod asks again after {@code retryAfter}.</li>
 *     <li><b>Co-op:</b> every current member's API values are shown to every member (Hypixel's API shows them to
 *     anyone); a member is marked {@code shared} (the mod compares with their tracked values) only when they share
 *     the profile with the caller through the co-op grants, or it is the caller.</li>
 * </ul>
 */
@Service
public class HypixelNetworthService implements HypixelNetworthUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(HypixelNetworthService.class);
    /** Retry time while a fetch runs. */
    static final int PENDING_RETRY_SECONDS = 2;
    /** Retry time while the price feeds aren't loaded (the backend just started). */
    static final int NO_PRICES_RETRY_SECONDS = 30;
    /** Retry of the bazaar after a failed load. */
    static final long BAZAAR_RETRY_MILLIS = 60_000;

    private final FetchHypixelDataUseCase hypixel;
    private final HypixelStatusQuery hypixelStatus;
    private final PriceFeedQuery priceFeeds;
    private final PriceFeedReader feedReader;
    private final BazaarSource bazaarSource;
    private final CoopGrantQuery grants;
    private final PlayerNamesQuery names;
    private final Clock clock;
    private final HypixelNetworthProperties properties;
    private final Executor executor;
    private final ExecutorService ownExecutor;
    private final RateLimiter pollLimiter;
    private final RateLimiter fetchLimiter;

    /** Guards the three maps. */
    private final Object lock = new Object();
    private final Map<UUID, Computed> computed = new HashMap<>();
    private final Map<UUID, Job> running = new HashMap<>();
    private final Map<Key, Failure> failures = new HashMap<>();

    private volatile Prices prices;
    private volatile BazaarQuotes bazaar = BazaarQuotes.EMPTY;
    private volatile long bazaarLoadedAt = -1;

    @Autowired
    HypixelNetworthService(FetchHypixelDataUseCase hypixel, HypixelStatusQuery hypixelStatus,
            PriceFeedQuery priceFeeds, PriceFeedReader feedReader, BazaarSource bazaarSource, CoopGrantQuery grants,
            PlayerNamesQuery names, Clock clock, HypixelNetworthProperties properties) {
        this(hypixel, hypixelStatus, priceFeeds, feedReader, bazaarSource, grants, names, clock, properties,
                newPool(properties.threads()));
    }

    HypixelNetworthService(FetchHypixelDataUseCase hypixel, HypixelStatusQuery hypixelStatus,
            PriceFeedQuery priceFeeds, PriceFeedReader feedReader, BazaarSource bazaarSource, CoopGrantQuery grants,
            PlayerNamesQuery names, Clock clock, HypixelNetworthProperties properties, Executor executor) {
        this.hypixel = hypixel;
        this.hypixelStatus = hypixelStatus;
        this.priceFeeds = priceFeeds;
        this.feedReader = feedReader;
        this.bazaarSource = bazaarSource;
        this.grants = grants;
        this.names = names;
        this.clock = clock;
        this.properties = properties;
        this.executor = executor;
        this.ownExecutor = executor instanceof ExecutorService service ? service : null;
        this.pollLimiter = new RateLimiter(clock, properties.window());
        this.fetchLimiter = new RateLimiter(clock, properties.window());
    }

    private static ExecutorService newPool(int threads) {
        AtomicInteger n = new AtomicInteger();
        return Executors.newFixedThreadPool(Math.max(1, threads), runnable -> {
            Thread thread = new Thread(runnable, "networth-hypixel-" + n.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    void shutdown() {
        if (ownExecutor != null) {
            ownExecutor.shutdownNow();
        }
    }

    // ------------------------------------------------------------------ the use case

    @Override
    public NetworthApiResponse networth(UUID player, UUID profileId) {
        pollLimiter.acquire("networth-hypixel:" + player, properties.pollLimit());
        if (hypixelStatus.hypixelAvailability() == HypixelAvailability.DISABLED) {
            return unavailable(profileId, NetworthApi.REASON_DISABLED, null);
        }
        long now = clock.millis();
        Computed ready;
        synchronized (lock) {
            Computed cached = computed.get(profileId);
            if (cached != null && now < cached.expiresAt() && cached.members().containsKey(player)) {
                ready = cached;
            } else {
                Failure failure = failures.get(new Key(player, profileId));
                if (failure != null && now < failure.until()) {
                    return unavailable(profileId, failure.reason(), failure.retryAfter());
                }
                Job job = running.get(profileId);
                if (job == null) {
                    // 429 when the player starts too many fetches; a poll of a running fetch costs nothing here
                    fetchLimiter.acquire("networth-hypixel-fetch:" + player, properties.fetchLimit());
                    Job started = new Job(player);
                    running.put(profileId, started);
                    try {
                        executor.execute(() -> run(player, profileId, started));
                    } catch (RejectedExecutionException e) {
                        running.remove(profileId, started);
                        return unavailable(profileId, NetworthApi.REASON_ERROR, null);
                    }
                } else {
                    job.waiting().add(player);
                }
                return new NetworthApiResponse(NetworthApi.PENDING, null, PENDING_RETRY_SECONDS,
                        profileId.toString(), null, null, null, null, null);
            }
        }
        return ready(player, ready);
    }

    @Override
    public void forget(UUID player) {
        synchronized (lock) {
            computed.values().removeIf(c -> c.members().containsKey(player));
            failures.keySet().removeIf(key -> key.player().equals(player));
        }
    }

    /** Drops what expired and the limits' old windows. */
    @Scheduled(initialDelayString = "PT5M", fixedDelayString = "PT5M")
    public void cleanup() {
        long now = clock.millis();
        synchronized (lock) {
            computed.values().removeIf(c -> now >= c.expiresAt());
            failures.values().removeIf(f -> now >= f.until());
        }
        pollLimiter.purgeExpired();
        fetchLimiter.purgeExpired();
    }

    // ------------------------------------------------------------------ the fetch

    private void run(UUID player, UUID profileId, Job job) {
        Outcome outcome;
        try {
            outcome = compute(player, profileId);
        } catch (RuntimeException e) {
            // Never the values or the answer, only what kind of error it was.
            LOG.warn("Networth (API) of a profile failed: {}", e.getClass().getSimpleName());
            outcome = Outcome.failed(NetworthApi.REASON_ERROR, null, false);
        }
        long now = clock.millis();
        synchronized (lock) {
            running.remove(profileId, job);
            if (outcome.computed() != null) {
                computed.put(profileId, outcome.computed());
                for (UUID waiting : job.waiting()) {
                    if (!outcome.computed().members().containsKey(waiting)) {
                        // they are not on the profile; their own fetch would say so, but not sooner than this
                        hold(waiting, profileId, NetworthApi.REASON_NOT_FOUND, null, now);
                    }
                }
            } else {
                hold(player, profileId, outcome.reason(), outcome.retryAfter(), now);
                if (!outcome.onlyFetcher()) {
                    for (UUID waiting : job.waiting()) {
                        hold(waiting, profileId, outcome.reason(), outcome.retryAfter(), now);
                    }
                }
            }
        }
    }

    /** Remembers a failure so polls answer it until the hold or the retry time ends. Lock held. */
    private void hold(UUID player, UUID profileId, String reason, Integer retryAfter, long now) {
        long hold = Math.max(properties.failureHold().toMillis(), retryAfter == null ? 0 : retryAfter * 1000L);
        failures.put(new Key(player, profileId), new Failure(reason, retryAfter, now + hold));
    }

    private Outcome compute(UUID player, UUID profileId) {
        // Prices first: without them a fetch would cost budget for nothing.
        Prices book = prices();
        if (book == null) {
            return Outcome.failed(NetworthApi.REASON_NO_PRICES, NO_PRICES_RETRY_SECONDS, false);
        }
        HypixelFetch profiles = hypixel.profiles(player);
        Map<String, Object> body;
        switch (profiles) {
            case HypixelFetch.Ok ok -> body = ok.body();
            case HypixelFetch.Unavailable unavailable -> {
                return Outcome.failed(reason(unavailable.reason()), unavailable.retryAfterSeconds(), false);
            }
            case HypixelFetch.Rejected rejected -> {
                return Outcome.failed(NetworthApi.REASON_ERROR, null, true);
            }
        }
        Optional<Map<String, Object>> found = ApiProfileMapper.profile(body, profileId);
        Map<UUID, Map<String, Object>> members = found.map(ApiProfileMapper::members).orElse(Map.of());
        if (!members.containsKey(player)) {
            return Outcome.failed(NetworthApi.REASON_NOT_FOUND, null, true);
        }
        Map<String, Object> profile = found.get();

        // The museum is a second request; without budget for it the category says "not fetched".
        Map<String, Object> museum = hypixel.museum(profileId) instanceof HypixelFetch.Ok ok ? ok.body() : null;

        BazaarQuotes quotes = bazaar();
        PriceBook buyOrder = NetworthPriceBook.builder().bazaar(quotes, NetworthPriceMode.BO).market(book.market())
                .build();
        PriceBook instaBuy = NetworthPriceBook.builder().bazaar(quotes, NetworthPriceMode.IB).market(book.market())
                .build();
        Map<UUID, MemberValues> values = new LinkedHashMap<>();
        members.forEach((uuid, member) -> {
            Map<String, Object> museumMember = museum == null ? null : ApiProfileMapper.museumMember(museum, uuid);
            MemberInput input = ApiProfileMapper.member(uuid, member, profile, museumMember, museum != null);
            values.put(uuid, ApiValuation.value(input, book.calculator(), buyOrder, instaBuy));
        });
        long now = clock.millis();
        String name = profile.get("cute_name") instanceof String s ? s : null;
        return new Outcome(new Computed(profileId, name, now, now + properties.ttl().toMillis(), values), null, null,
                false);
    }

    /** The engine and the market prices from the price feeds, rebuilt when a feed changed; null without them. */
    private Prices prices() {
        Optional<PriceFeed> market = priceFeeds.current(PriceFeedName.MARKET);
        Optional<PriceFeed> catalog = priceFeeds.current(PriceFeedName.CATALOG);
        if (market.isEmpty() || catalog.isEmpty()) {
            return null;
        }
        Prices current = prices;
        if (current != null && current.marketEtag().equals(market.get().etag())
                && current.catalogEtag().equals(catalog.get().etag())) {
            return current;
        }
        Prices loaded = new Prices(market.get().etag(), catalog.get().etag(),
                PriceBook.of(Map.copyOf(feedReader.market(market.get()))),
                new ProfileNetworthCalculator(CatalogItems.fromFeed(feedReader.catalog(catalog.get()))));
        prices = loaded;
        return loaded;
    }

    /** The public bazaar, reused for {@code bazaarTtl}; after a failure the last copy (or none) for a minute. */
    private BazaarQuotes bazaar() {
        long now = clock.millis();
        long ttl = properties.bazaarTtl().toMillis();
        if (bazaarLoadedAt >= 0 && now - bazaarLoadedAt < ttl) {
            return bazaar;
        }
        try {
            bazaar = bazaarSource.load();
            bazaarLoadedAt = now;
        } catch (BazaarSource.BazaarUnavailableException e) {
            LOG.warn("Hypixel bazaar not loaded: {}", e.getMessage());
            bazaarLoadedAt = now - ttl + Math.min(ttl, BAZAAR_RETRY_MILLIS);
        }
        return bazaar;
    }

    private static String reason(HypixelAvailability availability) {
        return switch (availability) {
            case DISABLED -> NetworthApi.REASON_DISABLED;
            case KEY_INVALID -> NetworthApi.REASON_KEY_INVALID;
            case THROTTLED -> NetworthApi.REASON_THROTTLED;
            case DOWN -> NetworthApi.REASON_DOWN;
            case OK -> NetworthApi.REASON_ERROR;
        };
    }

    // ------------------------------------------------------------------ answers

    /** The caller first, then every other member; {@code shared}: the caller or sharing with them (co-op grants). */
    private NetworthApiResponse ready(UUID player, Computed values) {
        Set<UUID> sharing = new HashSet<>(grants.ownersSharingWith(player, values.profileId()));
        List<UUID> order = new ArrayList<>();
        order.add(player);
        values.members().keySet().stream().filter(m -> !m.equals(player)).forEach(order::add);
        Map<UUID, String> known = names.names(order);
        List<NetworthApiMemberDto> members = new ArrayList<>();
        for (UUID member : order) {
            MemberValues v = values.members().get(member);
            boolean self = member.equals(player);
            members.add(new NetworthApiMemberDto(member.toString(), known.get(member), self,
                    self || sharing.contains(member), v.categories(), v.totals(), v.pets()));
        }
        return new NetworthApiResponse(NetworthApi.READY, null, null, values.profileId().toString(),
                values.profileName(), values.fetchedAt(), values.expiresAt(), members, members.size());
    }

    private static NetworthApiResponse unavailable(UUID profileId, String reason, Integer retryAfter) {
        return new NetworthApiResponse(NetworthApi.UNAVAILABLE, reason, retryAfter, profileId.toString(), null, null,
                null, null, null);
    }

    // ------------------------------------------------------------------ state

    /** A computed profile: every current member's numbers (visibility is decided per request). */
    private record Computed(UUID profileId, String profileName, long fetchedAt, long expiresAt,
            Map<UUID, MemberValues> members) {
    }

    /** A running fetch: who started it and who else waits for it. */
    private record Job(UUID fetcher, Set<UUID> waiting) {
        Job(UUID fetcher) {
            this(fetcher, new HashSet<>());
        }
    }

    private record Key(UUID player, UUID profileId) {
    }

    private record Failure(String reason, Integer retryAfter, long until) {
    }

    /**
     * Result of one fetch: the values, or why there are none.
     *
     * @param onlyFetcher whether the failure is about the fetching player only (not on the profile, refused request):
     *                    other waiting members then start their own fetch
     */
    private record Outcome(Computed computed, String reason, Integer retryAfter, boolean onlyFetcher) {
        static Outcome failed(String reason, Integer retryAfter, boolean onlyFetcher) {
            return new Outcome(null, reason, retryAfter, onlyFetcher);
        }
    }

    private record Prices(String marketEtag, String catalogEtag, PriceBook market,
            ProfileNetworthCalculator calculator) {
    }
}
