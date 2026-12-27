package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.backend.BackendAuth;
import de.vantrex.skysens.client.backend.BackendClient;
import de.vantrex.skysens.client.backend.BackendHttpException;
import com.google.gson.reflect.TypeToken;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoopStateDto;
import de.vantrex.skysens.shared.bi.api.CoverageResponse;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.EventPage;
import de.vantrex.skysens.shared.bi.api.LatestResponse;
import de.vantrex.skysens.shared.bi.api.NetworthApiResponse;
import de.vantrex.skysens.shared.bi.api.NetworthItemsResponse;
import de.vantrex.skysens.shared.bi.api.NetworthLatestResponse;
import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesResponse;
import de.vantrex.skysens.shared.bi.api.ProfileDto;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.SeriesResponse;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import de.vantrex.skysens.shared.bi.api.StoredEvent;
import de.vantrex.skysens.shared.bi.api.TotalsResponse;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.EventSources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.net.ConnectException;
import java.net.URLEncoder;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Read access to the BI backend for the dashboard ({@code features/bi/}). Every call returns at once with a
 * {@link CompletableFuture}; the HTTP request runs on the query threads ("SkySens BI Query", daemons), never on the
 * client thread, with the timeouts of {@link BackendClient}. Results are cached for {@link #CACHE_TTL_MS} per
 * request, so switching tabs back and forth costs no requests; failures are not cached.
 * <p>
 * It never logs in itself: logging in stays with the uploader thread (one login path). Without a valid token a
 * query fails with {@link Problem#NOT_LOGGED_IN}, and the dashboard shows the uploader's {@link BiStatus}. BI off
 * means no network: every query fails with {@link Problem#BI_OFF}. The one exception is {@link #deleteMyData()}, an
 * explicit request of the player, which the uploader runs (see {@link BiUploader#requestDelete()}).
 */
public final class BiQueryService {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    /** How long a result is reused. */
    public static final long CACHE_TTL_MS = 60_000L;
    private static final int IMPORT_MAX_PAGES = 20;
    private static final Type PROFILE_LIST = new TypeToken<List<ProfileDto>>() {
    }.getType();

    /** Why a query has no result. */
    public enum Problem {
        /** BI is turned off: no network. */
        BI_OFF,
        /** The backend URL in the options is not a valid http(s) URL. */
        INVALID_URL,
        /** No backend token (login running, failed or not tried yet). */
        NOT_LOGGED_IN,
        /** Connection refused, timeout or a server error. */
        UNREACHABLE,
        /** The backend refused the request (4xx other than 401). */
        REFUSED
    }

    /** A failed query. Unwrap a future's exception with {@link #problemOf(Throwable)}. */
    public static final class QueryException extends RuntimeException {
        private final Problem problem;

        public QueryException(@NotNull Problem problem, @NotNull String message) {
            super(message);
            this.problem = problem;
        }

        public @NotNull Problem problem() {
            return problem;
        }
    }

    /**
     * Profile, time range and member of a query. {@code profile}: a profile UUID, {@code "unknown"} or null (all).
     * {@code member}: null (own data), {@link QueryParams#MEMBER_ALL} (co-op total) or a member UUID; other members
     * are only visible on a specific profile they share (see {@code docs/architecture/bi.md#co-op-sharing}).
     */
    public record Scope(@Nullable String profile, @Nullable Long from, @Nullable Long to, @Nullable String member) {
        public Scope(@Nullable String profile, @Nullable Long from, @Nullable Long to) {
            this(profile, from, to, null);
        }
    }

    private record Cached(CompletableFuture<?> future, long createdAt) {
    }

    private final BackendClient client;
    private final BackendAuth auth;
    private final BiUploader uploader;
    private final Supplier<UUID> account;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();
    private final ExecutorService executor;

    BiQueryService(@NotNull BackendClient client, @NotNull BackendAuth auth, @NotNull BiUploader uploader,
                   @NotNull Supplier<UUID> account) {
        this.client = client;
        this.auth = auth;
        this.uploader = uploader;
        this.account = account;
        final AtomicInteger counter = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(2, runnable -> {
            final Thread thread = new Thread(runnable, "SkySens BI Query " + counter.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
    }

    // ------------------------------------------------------------------ queries

    /** {@code GET /profiles}: the player's known profiles. */
    public CompletableFuture<List<ProfileDto>> profiles() {
        return query(ApiPaths.PROFILES, PROFILE_LIST);
    }

    /** {@code GET /coop/{profileId}}: who shares this profile with the player, and whom the player shares with. */
    public CompletableFuture<CoopStateDto> coopState(@NotNull String profileId) {
        return query(ApiPaths.coop(encode(profileId)), CoopStateDto.class);
    }

    /** {@code GET /stats/totals}; {@code types} is a comma-separated prefix/type list or null (all). */
    public CompletableFuture<TotalsResponse> totals(@NotNull Scope scope, @Nullable String types) {
        return query(ApiPaths.STATS_TOTALS + params(scope).add(QueryParams.TYPES, types), TotalsResponse.class);
    }

    /** {@code GET /stats/breakdown} of one type. */
    public CompletableFuture<BreakdownResponse> breakdown(@NotNull Scope scope, @NotNull String type,
                                                          @NotNull StatsGroupBy groupBy, int limit) {
        return breakdown(scope, type, groupBy, limit, null);
    }

    /** As above, of the events whose attributes hold {@code attr} ({@code name:value}, null: all). */
    public CompletableFuture<BreakdownResponse> breakdown(@NotNull Scope scope, @NotNull String type,
                                                          @NotNull StatsGroupBy groupBy, int limit,
                                                          @Nullable String attr) {
        return query(ApiPaths.STATS_BREAKDOWN + params(scope).add(QueryParams.TYPE, type)
                .add(QueryParams.GROUP_BY, groupBy.name()).add(QueryParams.LIMIT, Integer.toString(limit))
                .add(QueryParams.ATTR, attr), BreakdownResponse.class);
    }

    /**
     * {@code GET /stats/series} of one type, bucketed in the client's time zone. If the backend refuses the zone id
     * (an id it doesn't know, or an odd offset), the series is fetched in UTC; {@link SeriesResponse#timeZone()}
     * tells which zone the buckets are aligned to.
     */
    public CompletableFuture<SeriesResponse> series(@NotNull Scope scope, @NotNull String type,
                                                    @NotNull SeriesBucket bucket) {
        return series(scope, type, null, null, bucket, false);
    }

    /**
     * As {@link #series(Scope, String, SeriesBucket)}, of one {@code key} (null: all keys) and of the events whose
     * attributes hold {@code attr} ({@code name:value}, null: all); {@code last}: every point also carries the
     * newest SNAPSHOT reading of its bucket ({@code SeriesPoint#last()}, purse over time).
     */
    public CompletableFuture<SeriesResponse> series(@NotNull Scope scope, @NotNull String type, @Nullable String key,
                                                    @Nullable String attr, @NotNull SeriesBucket bucket,
                                                    boolean last) {
        final String zone = ZoneId.systemDefault().getId();
        final String path = ApiPaths.STATS_SERIES + params(scope).add(QueryParams.TYPE, type)
                .add(QueryParams.KEY, key)
                .add(QueryParams.ATTR, attr)
                .add(QueryParams.BUCKET, bucket.name())
                .add(QueryParams.LAST, last ? "true" : null);
        return cached(path + "#" + zone, () -> {
            try {
                return fetch(path + "&" + QueryParams.TZ + "=" + encode(zone), SeriesResponse.class);
            } catch (QueryException e) {
                if (e.problem() != Problem.REFUSED || "UTC".equals(zone)) {
                    throw e;
                }
                LOGGER.debug("[SkySens] BI: the backend refused time zone {}, using UTC", zone);
                return fetch(path + "&" + QueryParams.TZ + "=UTC", SeriesResponse.class);
            }
        });
    }

    /** {@code GET /stats/latest}: the latest SNAPSHOT per key of one type. */
    public CompletableFuture<LatestResponse> latest(@NotNull Scope scope, @NotNull String type) {
        return query(ApiPaths.STATS_LATEST + params(scope).add(QueryParams.TYPE, type), LatestResponse.class);
    }

    /** {@code GET /networth/latest}: the newest reading per category and container, as of {@code scope.to()}. */
    public CompletableFuture<NetworthLatestResponse> networthLatest(@NotNull Scope scope) {
        return query(ApiPaths.NETWORTH_LATEST + new Params().add(QueryParams.PROFILE, scope.profile())
                .add(QueryParams.MEMBER, scope.member())
                .add(QueryParams.TO, scope.to() == null ? null : scope.to().toString()), NetworthLatestResponse.class);
    }

    /** {@code GET /networth/series}: the category values per bucket, in the client's time zone (UTC if refused). */
    public CompletableFuture<NetworthSeriesResponse> networthSeries(@NotNull Scope scope,
                                                                    @NotNull SeriesBucket bucket) {
        final String zone = ZoneId.systemDefault().getId();
        final String path = ApiPaths.NETWORTH_SERIES + params(scope).add(QueryParams.BUCKET, bucket.name());
        return cached(path + "#" + zone, () -> {
            try {
                return fetch(path + "&" + QueryParams.TZ + "=" + encode(zone), NetworthSeriesResponse.class);
            } catch (QueryException e) {
                if (e.problem() != Problem.REFUSED || "UTC".equals(zone)) {
                    throw e;
                }
                return fetch(path + "&" + QueryParams.TZ + "=UTC", NetworthSeriesResponse.class);
            }
        });
    }

    /**
     * {@code GET /networth/hypixel}: the networth computed now from the Hypixel profile API (T085). Never cached here:
     * the answer turns from {@code PENDING} to {@code READY} within seconds, and the backend keeps a READY answer for
     * two minutes itself.
     */
    public CompletableFuture<NetworthApiResponse> networthHypixel(@NotNull String profileId) {
        if (!SkysensConfig.getInstance().biCategory.enabled) {
            return CompletableFuture.failedFuture(new QueryException(Problem.BI_OFF, "BI is off"));
        }
        final String path = ApiPaths.NETWORTH_HYPIXEL + new Params().add(QueryParams.PROFILE, profileId);
        return CompletableFuture.supplyAsync(() -> fetch(path, NetworthApiResponse.class), executor);
    }

    /**
     * {@code GET /networth/items}: the current items sorted by the value of the selected mode and toggles, one page
     * ({@code limit}, {@code offset}), plus the separate list of unpriced items. {@code container}: only this one.
     */
    public CompletableFuture<NetworthItemsResponse> networthItems(@NotNull Scope scope,
                                                                  @NotNull NetworthPriceMode mode,
                                                                  boolean nonCosmetic, boolean noSoulbound,
                                                                  @Nullable String container, int limit,
                                                                  int offset) {
        return query(ApiPaths.NETWORTH_ITEMS + new Params().add(QueryParams.PROFILE, scope.profile())
                .add(QueryParams.MEMBER, scope.member()).add(QueryParams.MODE, mode.name())
                .add(QueryParams.NON_COSMETIC, nonCosmetic ? "true" : null)
                .add(QueryParams.NO_SOULBOUND, noSoulbound ? "true" : null)
                .add(QueryParams.CONTAINER, container).add(QueryParams.LIMIT, Integer.toString(limit))
                .add(QueryParams.OFFSET, offset == 0 ? null : Integer.toString(offset)), NetworthItemsResponse.class);
    }

    /** {@code GET /stats/coverage}: the tracked intervals of the range. */
    public CompletableFuture<CoverageResponse> coverage(@NotNull Scope scope) {
        return query(ApiPaths.STATS_COVERAGE + params(scope), CoverageResponse.class);
    }

    /** {@code GET /events}: the newest raw events of the range (first page only). */
    public CompletableFuture<EventPage> events(@NotNull Scope scope, @Nullable String types, int limit) {
        return events(scope, types, limit, null);
    }

    /** As above, of the events whose attributes hold {@code attr} ({@code name:value}, null: all). */
    public CompletableFuture<EventPage> events(@NotNull Scope scope, @Nullable String types, int limit,
                                               @Nullable String attr) {
        return query(ApiPaths.EVENTS + params(scope).add(QueryParams.TYPES, types)
                .add(QueryParams.LIMIT, Integer.toString(limit)).add(QueryParams.ATTR, attr), EventPage.class);
    }

    /**
     * {@code GET /events}, newest first, page by page until {@code max} events or the last page. The result's
     * {@code nextCursor} is set when {@code max} cut the list (more events exist), else null.
     */
    public CompletableFuture<EventPage> eventsUpTo(@NotNull Scope scope, @Nullable String types, @Nullable String attr,
                                                   int max) {
        final String key = ApiPaths.EVENTS + params(scope).add(QueryParams.TYPES, types).add(QueryParams.ATTR, attr);
        return cached(key + "#upTo" + max, () -> {
            final List<StoredEvent> found = new ArrayList<>();
            String cursor = null;
            while (found.size() < max) {
                final int pageSize = Math.min(EventLimits.MAX_EVENTS_PAGE, max - found.size());
                final EventPage page = fetch(ApiPaths.EVENTS + params(scope).add(QueryParams.TYPES, types)
                        .add(QueryParams.ATTR, attr).add(QueryParams.LIMIT, Integer.toString(pageSize))
                        .add(QueryParams.CURSOR, cursor), EventPage.class);
                if (page.events() != null) {
                    found.addAll(page.events());
                }
                cursor = page.nextCursor();
                if (cursor == null || cursor.isEmpty()) {
                    return new EventPage(found, null);
                }
            }
            return new EventPage(found, cursor);
        });
    }

    /**
     * The events of the one-time legacy import ({@code source = import}) of the given types: they have no profile,
     * so they are searched in the {@code unknown} bucket, page by page (newest first, at most
     * {@link #IMPORT_MAX_PAGES} pages). The dashboard shows them as the "before BI" bucket and takes them out of
     * ranged totals, charts and breakdowns (their {@code occurredAt} is only the import time).
     */
    public CompletableFuture<List<EventDto>> legacyImportEvents(@NotNull String types) {
        return cached("import#" + types, () -> {
            final List<EventDto> found = new ArrayList<>();
            String cursor = null;
            for (int page = 0; page < IMPORT_MAX_PAGES; page++) {
                final EventPage events = fetch(ApiPaths.EVENTS + new Params()
                        .add(QueryParams.PROFILE, QueryParams.PROFILE_UNKNOWN)
                        .add(QueryParams.TYPES, types)
                        .add(QueryParams.LIMIT, Integer.toString(EventLimits.MAX_EVENTS_PAGE))
                        .add(QueryParams.CURSOR, cursor), EventPage.class);
                if (events.events() != null) {
                    for (StoredEvent stored : events.events()) {
                        if (stored.event() != null && EventSources.IMPORT.equals(stored.event().source())) {
                            found.add(stored.event());
                        }
                    }
                }
                cursor = events.nextCursor();
                if (cursor == null || cursor.isEmpty()) {
                    break;
                }
            }
            return found;
        });
    }

    /**
     * Deletes all of the player's data on the backend and the local upload queue, see
     * {@link BiUploader#requestDelete()}. Completes with the number of deleted events. Clears the cache.
     */
    public CompletableFuture<Long> deleteMyData() {
        return uploader.requestDelete().whenComplete((count, error) -> cache.clear());
    }

    /** Forgets every cached result ("Refresh"). */
    public void refresh() {
        cache.clear();
    }

    /** Asks the uploader to log in again right away (the dashboard's "Retry"). */
    public void retryLogin() {
        uploader.retryNow();
    }

    /** The problem behind a failed future ({@link CompletionException} unwrapped), or null if it is something else. */
    public static @Nullable QueryException problemOf(@Nullable Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause instanceof QueryException query ? query : null;
    }

    // ------------------------------------------------------------------ plumbing

    private <T> CompletableFuture<T> query(String pathAndQuery, Type type) {
        return cached(pathAndQuery, () -> fetch(pathAndQuery, type));
    }

    @SuppressWarnings("unchecked")
    private <T> CompletableFuture<T> cached(String path, Supplier<T> task) {
        if (!SkysensConfig.getInstance().biCategory.enabled) {
            // BI off: no network and nothing from before (the cache could hold another account's or URL's data)
            cache.clear();
            return CompletableFuture.failedFuture(new QueryException(Problem.BI_OFF, "BI is off"));
        }
        // results belong to one backend and one account
        final String key = SkysensConfig.getInstance().biCategory.backendUrl + "|" + account.get() + "|" + path;
        final long now = System.currentTimeMillis();
        final Cached hit = cache.get(key);
        if (hit != null && now - hit.createdAt() < CACHE_TTL_MS && !hit.future().isCompletedExceptionally()) {
            return (CompletableFuture<T>) hit.future();
        }
        final CompletableFuture<T> future = CompletableFuture.supplyAsync(task, executor);
        cache.put(key, new Cached(future, now));
        future.whenComplete((value, error) -> {
            if (error != null) {
                cache.remove(key, new Cached(future, now));
            }
        });
        return future;
    }

    /** One request on a query thread. Throws {@link QueryException}. */
    private <T> T fetch(String pathAndQuery, Type type) {
        if (!SkysensConfig.getInstance().biCategory.enabled) {
            throw new QueryException(Problem.BI_OFF, "BI is off");
        }
        final String origin;
        try {
            origin = JoinHash.normaliseOrigin(Objects.requireNonNullElse(
                    SkysensConfig.getInstance().biCategory.backendUrl, ""));
        } catch (IllegalArgumentException e) {
            throw new QueryException(Problem.INVALID_URL, "The backend URL is not a valid http(s) URL");
        }
        final UUID player = account.get();
        final BackendAuth.Session session = player == null ? null : auth.valid(origin, player);
        if (session == null) {
            throw new QueryException(Problem.NOT_LOGGED_IN, "Not logged in");
        }
        try {
            return client.get(origin, pathAndQuery, session.token(), type);
        } catch (BackendHttpException e) {
            if (e.status() == 401) {
                auth.invalidate();
                uploader.wake(); // the uploader logs in again
                throw new QueryException(Problem.NOT_LOGGED_IN, "Login expired");
            }
            if (e.isServerError()) {
                throw new QueryException(Problem.UNREACHABLE, e.shortText());
            }
            throw new QueryException(Problem.REFUSED, e.shortText());
        } catch (HttpTimeoutException e) {
            throw new QueryException(Problem.UNREACHABLE, "timed out");
        } catch (ConnectException e) {
            throw new QueryException(Problem.UNREACHABLE, "connection refused");
        } catch (IOException e) {
            throw new QueryException(Problem.UNREACHABLE,
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    private static Params params(Scope scope) {
        return new Params()
                .add(QueryParams.PROFILE, scope.profile())
                .add(QueryParams.FROM, scope.from() == null ? null : scope.from().toString())
                .add(QueryParams.TO, scope.to() == null ? null : scope.to().toString())
                .add(QueryParams.MEMBER, scope.member());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** Query string builder; null values are left out, every value is URL-encoded. */
    private static final class Params {
        private final StringBuilder query = new StringBuilder();

        Params add(String name, @Nullable String value) {
            if (value != null) {
                query.append(query.isEmpty() ? '?' : '&').append(name).append('=').append(encode(value));
            }
            return this;
        }

        @Override
        public String toString() {
            return query.toString();
        }
    }
}
