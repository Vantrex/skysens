package de.vantrex.skysens.backend.progress.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi;
import de.vantrex.skysens.backend.progress.application.port.out.ProgressStore;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.HypixelAvailability;
import de.vantrex.skysens.backend.progress.domain.RateLimitInfo;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.backend.progress.domain.StoredProgress;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** The on-demand fetch: statuses, single flight, queue bound, budget, failures, deletes and privacy. No Spring. */
class SkyblockProgressServiceTest {

    private static final UUID PROFILE = UUID.fromString("5e5e5e5e-5e5e-4e5e-8e5e-5e5e5e5e5e5e");

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-04T12:00:00Z"));
    private final FakeHypixel hypixel = new FakeHypixel();
    private final FakeStore store = new FakeStore();
    private final Map<UUID, List<UUID>> sharing = new HashMap<>();
    private final UUID player = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    private SkyblockProgressService service(int queueSize, int requests) {
        HypixelProperties properties = new HypixelProperties("key", "https://api.hypixel.example",
                Duration.ofSeconds(5), Duration.ofSeconds(20), requests, Duration.ofMinutes(5), 0.8,
                Duration.ofMinutes(60), queueSize, 60, Duration.ofMinutes(10), Duration.ofMinutes(30),
                Duration.ofMinutes(5), Duration.ofHours(24), Duration.ofDays(30));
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
        return new SkyblockProgressService(hypixel, store, grants, names, clock, properties);
    }

    private SkyblockProgressService service() {
        return service(200, 300);
    }

    private List<SkyblockProfile> profilesOf(UUID uuid) {
        return List.of(new SkyblockProfile(PROFILE, "Lemon", true, null, 0, List.of(
                new SkyblockProfile.Member(uuid, Map.of("WHEAT", 100L), List.of("WHEAT_1")),
                new SkyblockProfile.Member(member, Map.of("WHEAT", 50L), List.of("WHEAT_2")))));
    }

    @Test
    void firstCallQueuesThenTheWorkerFetchesAndTheDataIsFresh() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(profilesOf(uuid), RateLimitInfo.NONE);

        SkyblockProgressDto queued = service.progress(player, null);
        assertThat(queued.status()).isEqualTo(SkyblockProgressStatus.QUEUED);
        assertThat(queued.progress()).isNull();
        assertThat(queued.retryAfterSeconds()).isGreaterThanOrEqualTo(2);
        // single flight: asking again doesn't queue twice
        service.progress(player, null);

        service.work();
        assertThat(hypixel.requested).containsExactly(player);

        SkyblockProgressDto fresh = service.progress(player, null);
        assertThat(fresh.status()).isEqualTo(SkyblockProgressStatus.FRESH);
        assertThat(fresh.retryAfterSeconds()).isNull();
        assertThat(fresh.fetchedAt()).isEqualTo(clock.millis());
        assertThat(fresh.nextRefreshAt()).isEqualTo(clock.millis() + Duration.ofMinutes(60).toMillis());
        assertThat(fresh.progress().profileName()).isEqualTo("Lemon");
        assertThat(fresh.progress().collections().getFirst().total()).isEqualTo(150);
        assertThat(fresh.progress().collections().getFirst().own()).isEqualTo(100);

        // within the refresh interval nothing is fetched again
        clock.advance(Duration.ofMinutes(59));
        assertThat(service.progress(player, null).status()).isEqualTo(SkyblockProgressStatus.FRESH);
        service.work();
        assertThat(hypixel.requested).hasSize(1);

        // after it: the old data plus a queued refresh
        clock.advance(Duration.ofMinutes(2));
        SkyblockProgressDto refreshing = service.progress(player, null);
        assertThat(refreshing.status()).isEqualTo(SkyblockProgressStatus.REFRESHING);
        assertThat(refreshing.progress()).isNotNull();
        service.work();
        assertThat(hypixel.requested).hasSize(2);
    }

    @Test
    void membersAppearOnlyWithAShareGrant() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(profilesOf(uuid), RateLimitInfo.NONE);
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
    void unknownProfileOfFreshDataIs404() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(profilesOf(uuid), RateLimitInfo.NONE);
        service.progress(player, null);
        service.work();

        assertThat(service.progress(player, PROFILE).progress().profileId()).isEqualTo(PROFILE.toString());
        assertThatThrownBy(() -> service.progress(player, UUID.randomUUID()))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.status()).isEqualTo(ApiException.Status.NOT_FOUND));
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
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(profilesOf(uuid), RateLimitInfo.NONE);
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
    }

    @Test
    void deleteRemovesDataAndQueueEntry() {
        SkyblockProgressService service = service();
        hypixel.answer = uuid -> new HypixelApi.ProfilesResult.Ok(profilesOf(uuid), RateLimitInfo.NONE);
        service.progress(player, null);
        service.work();
        service.delete(player);
        assertThat(store.rows).doesNotContainKey(player);

        service.progress(player, null);
        service.delete(player);
        service.work();
        assertThat(hypixel.requested).hasSize(1);
    }

    @Test
    void catalogsAreLoadedOnceAndRetriedAfterAFailure() {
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
        clock.advance(Duration.ofHours(24));
        service.work();
        assertThat(hypixel.catalogLoads).isEqualTo(3);
    }

    @Test
    void cleanupDeletesUnreadData() {
        SkyblockProgressService service = service();
        service.cleanup();
        assertThat(store.deletedBefore).isEqualTo(clock.instant().minus(Duration.ofDays(30)));
    }

    private static final class FakeHypixel implements HypixelApi {
        boolean configured = true;
        Function<UUID, ProfilesResult> answer = uuid -> new ProfilesResult.Ok(List.of(), RateLimitInfo.NONE);
        final List<UUID> requested = new ArrayList<>();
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
        final Map<UUID, StoredProgress> rows = new HashMap<>();
        final Deque<UUID> reads = new ArrayDeque<>();
        Instant deletedBefore;

        @Override
        public Optional<StoredProgress> read(UUID player, Instant now) {
            reads.add(player);
            return Optional.ofNullable(rows.get(player));
        }

        @Override
        public void save(UUID player, List<SkyblockProfile> profiles, Instant fetchedAt) {
            rows.put(player, new StoredProgress(profiles, fetchedAt));
        }

        @Override
        public void delete(UUID player) {
            rows.remove(player);
        }

        @Override
        public int deleteUnreadBefore(Instant before) {
            deletedBefore = before;
            return 0;
        }
    }
}
