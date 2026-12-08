package de.vantrex.skysens.backend.progress.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.progress.application.port.out.CatalogStore;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi.TreeResult;
import de.vantrex.skysens.backend.progress.application.port.out.ProgressStore;
import de.vantrex.skysens.backend.progress.domain.CachedProfile;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.HypixelAvailability;
import de.vantrex.skysens.backend.progress.domain.HypixelFetch;
import de.vantrex.skysens.backend.progress.domain.RateLimitInfo;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.backend.progress.domain.StoredCatalogs;
import de.vantrex.skysens.backend.progress.domain.StoredProgress;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * The on-demand fetch: statuses, the caching rules (own row, co-op reuse, single flight, negative results, lists
 * across restarts), queue bound, budget, failures, deletes and privacy. No Spring, no Hypixel.
 */
class SkyblockProgressServiceTest {

    private static final UUID PROFILE = UUID.fromString("5e5e5e5e-5e5e-4e5e-8e5e-5e5e5e5e5e5e");

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-04T12:00:00Z"));
    private final FakeHypixel hypixel = new FakeHypixel();
    private final FakeStore store = new FakeStore();
    private final FakeCatalogStore catalogStore = new FakeCatalogStore();
    private final Map<UUID, List<UUID>> sharing = new HashMap<>();
    private final UUID player = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    private SkyblockProgressService service(int queueSize, int requests) {
        HypixelProperties properties = new HypixelProperties("key", "https://api.hypixel.example",
                Duration.ofSeconds(5), Duration.ofSeconds(20), requests, Duration.ofMinutes(5), 0.8,
                Duration.ofMinutes(60), Duration.ofMinutes(10), queueSize, 60, Duration.ofMinutes(10),
                Duration.ofMinutes(30), Duration.ofMinutes(5), Duration.ofHours(1), Duration.ofDays(30));
        CoopGrantQuery grants = new CoopGrantQuery() {
            @Override
            public List<UUID> ownersSharingWith(UUID reader, UUID profileId) {
                return sharing.getOrDefault(reader, List.of());
            }

            @Override
            public Set<UUID> profilesWithGrants(UUID p) {
                return Set.of();
            }
        };
        PlayerNamesQuery names = (Collection<UUID> players) -> Map.of(member, "Member");
        return new SkyblockProgressService(hypixel, store, catalogStore, grants, names, clock, properties);
    }

    private SkyblockProgressService service() {
        return service(200, 300);
    }

    /** {@link #PROFILE} with {@code uuid} (selected) and {@link #member}. */
    private List<SkyblockProfile> profilesOf(UUID uuid) {
        return List.of(new SkyblockProfile(PROFILE, "Lemon", true, null, 0, List.of(
                new SkyblockProfile.Member(uuid, Map.of("WHEAT", 100L), List.of("WHEAT_1")),
                new SkyblockProfile.Member(member, Map.of("WHEAT", 50L), List.of("WHEAT_2")))));
    }

    private void answerWithProfiles() {
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(profilesOf(uuid), RateLimitInfo.NONE);
    }

    @Test
    void firstCallQueuesThenTheWorkerFetchesAndTheDataIsFresh() {
        SkyblockProgressService service = service();
        answerWithProfiles();

        SkyblockProgressDto queued = service.progress(player, null);
        assertThat(queued.status()).isEqualTo(SkyblockProgressStatus.QUEUED);
        assertThat(queued.progress()).isNull();
        assertThat(queued.retryAfterSeconds()).isGreaterThanOrEqualTo(2);
        service.progress(player, null);

        service.work();
        assertThat(hypixel.requested).containsExactly(player);

        SkyblockProgressDto fresh = service.progress(player, null);
        assertThat(fresh.status()).isEqualTo(SkyblockProgressStatus.FRESH);
        assertThat(fresh.retryAfterSeconds()).isNull();
        assertThat(fresh.fetchedAt()).isEqualTo(clock.millis());
        assertThat(fresh.nextRefreshAt()).isEqualTo(clock.millis() + Duration.ofMinutes(60).toMillis());
        assertThat(fresh.progress().profileName()).isEqualTo("Lemon");
        assertThat(fresh.progress().selected()).isTrue();
        assertThat(fresh.progress().collections().getFirst().total()).isEqualTo(150);
        assertThat(fresh.progress().collections().getFirst().own()).isEqualTo(100);

        // after the refresh interval: the old data plus a queued refresh
        clock.advance(Duration.ofMinutes(61));
        SkyblockProgressDto refreshing = service.progress(player, null);
        assertThat(refreshing.status()).isEqualTo(SkyblockProgressStatus.REFRESHING);
        assertThat(refreshing.progress()).isNotNull();
        service.work();
        assertThat(hypixel.requested).hasSize(2);
    }

    /** Rule 1: within the refresh interval nothing reaches Hypixel, whatever is asked. */
    @Test
    void freshRowNeverCallsHypixelWhateverIsAsked() {
        SkyblockProgressService service = service();
        answerWithProfiles();
        service.progress(player, null);
        service.work();

        for (int minute = 0; minute < 60; minute += 6) {
            assertThat(service.progress(player, null).status()).isEqualTo(SkyblockProgressStatus.FRESH);
            assertThat(service.progress(player, PROFILE).status()).isEqualTo(SkyblockProgressStatus.FRESH);
            assertThatThrownBy(() -> service.progress(player, UUID.randomUUID()))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.status()).isEqualTo(ApiException.Status.NOT_FOUND));
            service.work();
            clock.advance(Duration.ofMinutes(6));
        }
        assertThat(hypixel.requested).hasSize(1);
    }

    /** Rule 2: a co-op member asking for the profile within the interval reuses the other member's fetch. */
    @Test
    void coopMemberReusesTheProfileFetch() {
        SkyblockProgressService service = service();
        answerWithProfiles();
        service.progress(player, null);
        service.work();
        clock.advance(Duration.ofMinutes(30));

        SkyblockProgressDto reused = service.progress(member, PROFILE);
        assertThat(reused.status()).isEqualTo(SkyblockProgressStatus.FRESH);
        assertThat(reused.fetchedAt()).isEqualTo(clock.millis() - Duration.ofMinutes(30).toMillis());
        assertThat(reused.progress().collections().getFirst().own()).isEqualTo(50);
        assertThat(reused.progress().selected()).as("the fetching member's selection is not the reader's").isNull();
        service.work();
        assertThat(hypixel.requested).containsExactly(player);

        // without a profile the member needs their own fetch (only it tells their selected profile)
        assertThat(service.progress(member, null).status()).isEqualTo(SkyblockProgressStatus.QUEUED);
        // someone who is not a member never gets the cached profile
        UUID stranger = UUID.randomUUID();
        SkyblockProgressDto strangerAnswer = service.progress(stranger, PROFILE);
        assertThat(strangerAnswer.status()).isEqualTo(SkyblockProgressStatus.QUEUED);
        assertThat(strangerAnswer.progress()).isNull();
    }

    @Test
    void cachedProfileIsNotReusedAfterTheInterval() {
        SkyblockProgressService service = service();
        answerWithProfiles();
        service.progress(player, null);
        service.work();
        clock.advance(Duration.ofMinutes(61));

        assertThat(service.progress(member, PROFILE).status()).isEqualTo(SkyblockProgressStatus.QUEUED);
        service.work();
        assertThat(hypixel.requested).containsExactly(player, member);
    }

    /** Rule 3: concurrent requests of one player cause one Hypixel request. */
    @Test
    void concurrentRequestsCauseOneCall() throws Exception {
        SkyblockProgressService service = service();
        answerWithProfiles();
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<SkyblockProgressDto>> answers = new ArrayList<>();
            for (int i = 0; i < 32; i++) {
                answers.add(pool.submit(() -> {
                    start.await();
                    return service.progress(player, null);
                }));
            }
            start.countDown();
            for (Future<SkyblockProgressDto> answer : answers) {
                assertThat(answer.get().status()).isEqualTo(SkyblockProgressStatus.QUEUED);
            }
        } finally {
            pool.shutdown();
        }
        service.work();
        service.work();
        assertThat(hypixel.requested).containsExactly(player);
    }

    /** Rule 3 per profile: a member asking for a profile another member's pending fetch covers waits for it. */
    @Test
    void membersAskingForTheSameProfileShareOneFetch() {
        SkyblockProgressService service = service();
        answerWithProfiles();
        service.progress(player, PROFILE);
        SkyblockProgressDto waiting = service.progress(member, PROFILE);
        assertThat(waiting.status()).isEqualTo(SkyblockProgressStatus.QUEUED);

        service.work();
        assertThat(hypixel.requested).containsExactly(player);
        assertThat(service.progress(member, PROFILE).status()).isEqualTo(SkyblockProgressStatus.FRESH);
        service.work();
        assertThat(hypixel.requested).containsExactly(player);
    }

    /** Rule 2 in the queue: a queued fetch whose profile another member's fetch cached meanwhile is skipped. */
    @Test
    void queuedFetchIsSkippedWhenAnotherMembersFetchCachedItsProfile() {
        SkyblockProgressService service = service();
        answerWithProfiles();
        service.progress(player, null); // no stored data: nothing known that the fetch covers
        service.progress(member, PROFILE); // queued behind it
        service.work();
        assertThat(hypixel.requested).containsExactly(player);
        assertThat(service.progress(member, PROFILE).status()).isEqualTo(SkyblockProgressStatus.FRESH);
    }

    /** Rule 4: no SkyBlock profile is reused for the shorter negative interval, not forever and not just once. */
    @Test
    void noProfileIsCachedForTheNegativeInterval() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(List.of(), RateLimitInfo.NONE);
        service.progress(player, null);
        service.work();

        clock.advance(Duration.ofMinutes(9));
        assertThatThrownBy(() -> service.progress(player, null)).isInstanceOf(ApiException.class);
        service.work();
        assertThat(hypixel.requested).hasSize(1);

        clock.advance(Duration.ofMinutes(2));
        assertThat(service.progress(player, null).status()).isEqualTo(SkyblockProgressStatus.REFRESHING);
        service.work();
        assertThat(hypixel.requested).hasSize(2);
    }

    /** Rule 4: Collections API off on the selected profile is reused for the negative interval. */
    @Test
    void collectionsApiOffIsCachedForTheNegativeInterval() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(List.of(new SkyblockProfile(PROFILE, "Lemon", true,
                null, 0, List.of(new SkyblockProfile.Member(uuid, null, List.of())))), RateLimitInfo.NONE);
        service.progress(player, null);
        service.work();

        SkyblockProgressDto off = service.progress(player, null);
        assertThat(off.status()).isEqualTo(SkyblockProgressStatus.FRESH);
        assertThat(off.progress().collectionsApiEnabled()).isFalse();
        assertThat(off.nextRefreshAt()).isEqualTo(off.fetchedAt() + Duration.ofMinutes(10).toMillis());
        clock.advance(Duration.ofMinutes(11));
        assertThat(service.progress(player, null).status()).isEqualTo(SkyblockProgressStatus.REFRESHING);
    }

    @Test
    void refusedRequestWaitsForTheErrorRetry() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Rejected(422, RateLimitInfo.NONE);
        service.progress(player, null);
        service.work();
        SkyblockProgressDto dto = service.progress(player, null);
        assertThat(dto.unavailableReason()).isEqualTo(SkyblockProgressStatus.REASON_ERROR);
        service.work();
        assertThat(hypixel.requested).hasSize(1);
        clock.advance(Duration.ofMinutes(5));
        assertThat(service.progress(player, null).status()).isEqualTo(SkyblockProgressStatus.QUEUED);
    }

    @Test
    void membersAppearOnlyWithAShareGrant() {
        SkyblockProgressService service = service();
        answerWithProfiles();
        service.progress(player, null);
        service.work();

        assertThat(service.progress(player, null).progress().collections().getFirst().members()).isEmpty();

        sharing.put(player, List.of(member, UUID.randomUUID())); // a grant from someone not in the profile is ignored
        var members = service.progress(player, null).progress().collections().getFirst().members();
        assertThat(members).hasSize(1);
        assertThat(members.getFirst().name()).isEqualTo("Member");
        assertThat(members.getFirst().amount()).isEqualTo(50);
    }

    @Test
    void fullQueueIs429() {
        SkyblockProgressService service = service(2, 300);
        service.progress(UUID.randomUUID(), null);
        service.progress(UUID.randomUUID(), null);
        assertThatThrownBy(() -> service.progress(player, null))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(ApiException.Status.TOO_MANY_REQUESTS);
                    assertThat(e.retryAfterSeconds()).isPositive();
                });
    }

    @Test
    void theWorkerStaysWithinTheBudget() {
        // limit 5 * 0.8 = 4 per 5 minutes
        SkyblockProgressService service = service(200, 5);
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(List.of(), RateLimitInfo.NONE);
        for (int i = 0; i < 6; i++) {
            service.progress(UUID.randomUUID(), null);
        }
        service.work();
        assertThat(hypixel.requested).hasSize(4);
        clock.advance(Duration.ofMinutes(5));
        service.work();
        assertThat(hypixel.requested).hasSize(6);
    }

    @Test
    void throttleAndOutageRequeueAndReport() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Throttled(false, new RateLimitInfo(300, 0, 30));
        service.progress(player, null);
        service.work();
        assertThat(hypixel.requested).hasSize(1);
        assertThat(service.hypixelAvailability()).isEqualTo(HypixelAvailability.THROTTLED);
        SkyblockProgressDto waiting = service.progress(player, null);
        assertThat(waiting.status()).isEqualTo(SkyblockProgressStatus.QUEUED);
        assertThat(waiting.retryAfterSeconds()).isGreaterThanOrEqualTo(30);

        clock.advance(Duration.ofSeconds(31));
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Unreachable("HTTP 503", RateLimitInfo.NONE);
        service.work();
        assertThat(hypixel.requested).hasSize(2);
        SkyblockProgressDto down = service.progress(player, null);
        assertThat(down.status()).isEqualTo(SkyblockProgressStatus.UNAVAILABLE);
        assertThat(down.unavailableReason()).isEqualTo(SkyblockProgressStatus.REASON_DOWN);

        clock.advance(Duration.ofSeconds(31));
        answerWithProfiles();
        service.work();
        assertThat(service.progress(player, null).status()).isEqualTo(SkyblockProgressStatus.FRESH);
        assertThat(service.hypixelAvailability()).isEqualTo(HypixelAvailability.OK);
    }

    @Test
    void invalidKeyIsReported() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.KeyInvalid(RateLimitInfo.NONE);
        service.progress(player, null);
        service.work();
        SkyblockProgressDto dto = service.progress(player, null);
        assertThat(dto.status()).isEqualTo(SkyblockProgressStatus.UNAVAILABLE);
        assertThat(dto.unavailableReason()).isEqualTo(SkyblockProgressStatus.REASON_KEY_INVALID);
        assertThat(service.hypixelAvailability()).isEqualTo(HypixelAvailability.KEY_INVALID);
    }

    @Test
    void withoutKeyNothingIsFetched() {
        hypixel.configured = false;
        SkyblockProgressService service = service();
        SkyblockProgressDto dto = service.progress(player, null);
        assertThat(dto.status()).isEqualTo(SkyblockProgressStatus.UNAVAILABLE);
        assertThat(dto.unavailableReason()).isEqualTo(SkyblockProgressStatus.REASON_DISABLED);
        service.work();
        assertThat(hypixel.requested).isEmpty();
        assertThat(hypixel.catalogLoads).isZero();
        assertThat(service.hypixelAvailability()).isEqualTo(HypixelAvailability.DISABLED);
    }

    @Test
    void deleteDuringAFetchStoresNothing() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> {
            service.delete(uuid); // DELETE /me/data while Hypixel answers
            return new HypixelApi.ProfilesResult.Ok(profilesOf(uuid), RateLimitInfo.NONE);
        };
        service.progress(player, null);
        service.work();
        assertThat(store.rows).doesNotContainKey(player);
        assertThat(store.profiles).isEmpty();
    }

    @Test
    void deleteRemovesDataCachedProfilesAndQueueEntry() {
        SkyblockProgressService service = service();
        answerWithProfiles();
        service.progress(player, null);
        service.work();
        // the member deletes their data: the cached profile lists them, so it goes as well
        service.delete(member);
        assertThat(store.profiles).isEmpty();
        service.delete(player);
        assertThat(store.rows).doesNotContainKey(player);

        service.progress(player, null);
        service.delete(player);
        service.work();
        assertThat(hypixel.requested).hasSize(1);
    }

    /** Rule 5: the lists are loaded at most once per hour (resources-ttl), also across restarts. */
    @Test
    void catalogsAreLoadedOncePerHourAlsoAcrossRestarts() {
        SkyblockProgressService first = service();
        first.work();
        clock.advance(Duration.ofMinutes(30));
        first.work();
        assertThat(hypixel.catalogLoads).isEqualTo(1);
        assertThat(catalogStore.saved).isNotNull();

        // a restart (every deploy) within the hour: the stored lists are young enough, Hypixel is not asked
        clock.advance(Duration.ofMinutes(29));
        service().work();
        assertThat(hypixel.catalogLoads).isEqualTo(1);

        // a restart after the hour: loaded once more, then not again within the next hour
        clock.advance(Duration.ofMinutes(2));
        SkyblockProgressService later = service();
        later.work();
        clock.advance(Duration.ofMinutes(59));
        later.work();
        assertThat(hypixel.catalogLoads).isEqualTo(2);

        // the same instance after its hour: refreshed
        clock.advance(Duration.ofMinutes(1));
        later.work();
        assertThat(hypixel.catalogLoads).isEqualTo(3);
    }

    @Test
    void failedCatalogLoadIsRetriedAfterAMinute() {
        SkyblockProgressService service = service();
        hypixel.catalogFails = true;
        service.work();
        service.work();
        assertThat(hypixel.catalogLoads).isEqualTo(1);
        clock.advance(Duration.ofMinutes(1));
        hypixel.catalogFails = false;
        service.work();
        service.work();
        assertThat(hypixel.catalogLoads).isEqualTo(2);
    }

    @Test
    void cleanupDeletesUnreadDataAndOldCachedProfiles() {
        SkyblockProgressService service = service();
        service.cleanup();
        assertThat(store.deletedUnreadBefore).isEqualTo(clock.instant().minus(Duration.ofDays(30)));
        assertThat(store.deletedProfilesBefore).isEqualTo(clock.instant().minus(Duration.ofMinutes(60)));
    }

    @Test
    void keyedFetchesForOtherFeaturesShareTheBudgetAndThePauses() {
        // allowance = floor(10 * 0.8) = 8 requests per window, for the worker and FetchHypixelDataUseCase together
        SkyblockProgressService service = service(200, 10);
        for (int i = 0; i < 8; i++) {
            assertThat(service.profiles(player)).isInstanceOf(HypixelFetch.Ok.class);
        }
        HypixelFetch noBudget = service.museum(PROFILE);
        assertThat(noBudget).isInstanceOf(HypixelFetch.Unavailable.class);
        assertThat(((HypixelFetch.Unavailable) noBudget).reason()).isEqualTo(HypixelAvailability.THROTTLED);
        assertThat(hypixel.trees).hasSize(8);

        // the worker finds no budget either
        answerWithProfiles();
        service.progress(member, null);
        service.work();
        assertThat(hypixel.requested).isEmpty();

        // a 429 on a keyed fetch pauses the worker as well
        clock.advance(Duration.ofMinutes(5));
        hypixel.treeAnswer = path -> new TreeResult.Failed(
                new HypixelApi.ProfilesResult.Throttled(false, new RateLimitInfo(10, 0, 40)));
        HypixelFetch throttled = service.profiles(player);
        assertThat(((HypixelFetch.Unavailable) throttled).retryAfterSeconds()).isGreaterThanOrEqualTo(40);
        assertThat(service.hypixelAvailability()).isEqualTo(HypixelAvailability.THROTTLED);
        service.work();
        assertThat(hypixel.requested).isEmpty();
    }

    @Test
    void keyedFetchReportsKeyAndOutageAndRejection() {
        SkyblockProgressService service = service();
        hypixel.treeAnswer = path -> new TreeResult.Failed(new HypixelApi.ProfilesResult.Rejected(422,
                RateLimitInfo.NONE));
        assertThat(service.museum(PROFILE)).isEqualTo(new HypixelFetch.Rejected(422));
        hypixel.treeAnswer = path -> new TreeResult.Failed(new HypixelApi.ProfilesResult.Unreachable("HTTP 502",
                RateLimitInfo.NONE));
        assertThat(((HypixelFetch.Unavailable) service.profiles(player)).reason())
                .isEqualTo(HypixelAvailability.DOWN);
        // paused: no further request reaches Hypixel
        assertThat(((HypixelFetch.Unavailable) service.profiles(player)).reason())
                .isEqualTo(HypixelAvailability.DOWN);
        assertThat(hypixel.trees).hasSize(2);

        hypixel.configured = false;
        assertThat(service.profiles(player))
                .isEqualTo(new HypixelFetch.Unavailable(HypixelAvailability.DISABLED, 0));
    }

    private static final class FakeHypixel implements HypixelApi {
        volatile boolean configured = true;
        volatile Function<UUID, ProfilesResult> answer =
                uuid -> new ProfilesResult.Ok(List.of(), RateLimitInfo.NONE);
        final List<UUID> requested = Collections.synchronizedList(new ArrayList<>());
        int catalogLoads;
        boolean catalogFails;

        @Override
        public boolean configured() {
            return configured;
        }

        @Override
        public ProfilesResult profiles(UUID player) {
            requested.add(player);
            return answer.apply(player);
        }

        volatile Function<String, TreeResult> treeAnswer =
                path -> new TreeResult.Ok(Map.of("success", true), RateLimitInfo.NONE);
        final List<String> trees = Collections.synchronizedList(new ArrayList<>());

        @Override
        public TreeResult profilesTree(UUID player) {
            trees.add("profiles:" + player);
            return treeAnswer.apply("profiles");
        }

        @Override
        public TreeResult museumTree(UUID profileId) {
            trees.add("museum:" + profileId);
            return treeAnswer.apply("museum");
        }

        @Override
        public Catalogs catalogs() {
            catalogLoads++;
            if (catalogFails) {
                throw new HypixelUnavailableException("down", null);
            }
            return Catalogs.EMPTY;
        }
    }

    private static final class FakeStore implements ProgressStore {
        final Map<UUID, StoredProgress> rows = Collections.synchronizedMap(new HashMap<>());
        final Map<UUID, CachedProfile> profiles = Collections.synchronizedMap(new HashMap<>());
        Instant deletedUnreadBefore;
        Instant deletedProfilesBefore;

        @Override
        public Optional<StoredProgress> read(UUID player, Instant now) {
            return Optional.ofNullable(rows.get(player));
        }

        @Override
        public void save(UUID player, List<SkyblockProfile> fetched, Instant fetchedAt) {
            rows.put(player, new StoredProgress(fetched, fetchedAt));
            fetched.forEach(p -> profiles.put(p.profileId(), new CachedProfile(p, fetchedAt)));
        }

        @Override
        public Optional<CachedProfile> cachedProfile(UUID profileId) {
            return Optional.ofNullable(profiles.get(profileId));
        }

        @Override
        public void delete(UUID player) {
            rows.remove(player);
            profiles.values().removeIf(c -> c.profile().hasMember(player));
        }

        @Override
        public int deleteUnreadBefore(Instant before) {
            deletedUnreadBefore = before;
            return 0;
        }

        @Override
        public int deleteProfilesFetchedBefore(Instant before) {
            deletedProfilesBefore = before;
            return 0;
        }
    }

    private static final class FakeCatalogStore implements CatalogStore {
        StoredCatalogs saved;

        @Override
        public Optional<StoredCatalogs> load() {
            return Optional.ofNullable(saved);
        }

        @Override
        public void save(Catalogs catalogs, Instant fetchedAt) {
            saved = new StoredCatalogs(catalogs, fetchedAt);
        }
    }
}
