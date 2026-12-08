package de.vantrex.skysens.backend.networth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.networth.application.port.out.BazaarSource;
import de.vantrex.skysens.backend.networth.application.port.out.PriceFeedReader;
import de.vantrex.skysens.backend.networth.domain.api.BazaarQuotes;
import de.vantrex.skysens.backend.networth.domain.api.NbtFixtures;
import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.prices.application.port.in.PriceFeedQuery;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import de.vantrex.skysens.backend.progress.application.port.in.FetchHypixelDataUseCase;
import de.vantrex.skysens.backend.progress.domain.HypixelAvailability;
import de.vantrex.skysens.backend.progress.domain.HypixelFetch;
import de.vantrex.skysens.shared.bi.api.NetworthApi;
import de.vantrex.skysens.shared.bi.api.NetworthApiCategoryDto;
import de.vantrex.skysens.shared.bi.api.NetworthApiMemberDto;
import de.vantrex.skysens.shared.bi.api.NetworthApiResponse;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * The Networth (API) service with fakes (no Spring, no Hypixel): pending then ready, the 2-minute memory per profile
 * shared by members, co-op visibility, failures and their hold, prices first, deletes, limits.
 */
class HypixelNetworthServiceTest {

    private static final UUID PROFILE = UUID.fromString("6f6f6f6f-6f6f-4f6f-8f6f-6f6f6f6f6f6f");
    private static final UUID PLAYER = UUID.fromString("1f2e3d4c-5b6a-4798-8a7b-6c5d4e3f2a1b");
    private static final UUID MEMBER = UUID.fromString("2a2a2a2a-2a2a-4a2a-8a2a-2a2a2a2a2a2a");
    private static final UUID STRANGER = UUID.fromString("9d9d9d9d-9d9d-4d9d-8d9d-9d9d9d9d9d9d");

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-08T12:00:00Z"));
    private final Map<String, Object> profilesBody = NbtFixtures.load("/hypixel/networth-profiles.json");
    private final Map<String, Object> museumBody = NbtFixtures.load("/hypixel/networth-museum.json");
    private final List<String> requests = new ArrayList<>();
    private final Map<UUID, List<UUID>> sharing = new HashMap<>();
    private Function<UUID, HypixelFetch> profiles = uuid -> new HypixelFetch.Ok(profilesBody);
    private HypixelFetch museum = new HypixelFetch.Ok(museumBody);
    private HypixelAvailability availability = HypixelAvailability.OK;
    private boolean pricesLoaded = true;

    private HypixelNetworthService service() {
        FetchHypixelDataUseCase hypixel = new FetchHypixelDataUseCase() {
            @Override
            public HypixelFetch profiles(UUID player) {
                requests.add("profiles");
                return profiles.apply(player);
            }

            @Override
            public HypixelFetch museum(UUID profileId) {
                requests.add("museum");
                return museum;
            }
        };
        PriceFeedQuery feeds = name -> pricesLoaded
                ? Optional.of(new PriceFeed(name, clock.instant(), "etag-" + name.key(), new byte[0]))
                : Optional.empty();
        PriceFeedReader reader = new PriceFeedReader() {
            @Override
            public Map<String, Double> market(PriceFeed feed) {
                return Map.of("ESSENCE_WITHER", 4000.0);
            }

            @Override
            public Map<String, NetworthCatalogItem> catalog(PriceFeed feed) {
                return Map.of();
            }
        };
        BazaarSource bazaar = () -> new BazaarQuotes(Map.of("WHEAT", new BazaarQuotes.Quote(2, 3)));
        CoopGrantQuery grants = new CoopGrantQuery() {
            @Override
            public List<UUID> ownersSharingWith(UUID reader, UUID profileId) {
                return sharing.getOrDefault(reader, List.of());
            }

            @Override
            public Set<UUID> profilesWithGrants(UUID player) {
                return Set.of();
            }
        };
        PlayerNamesQuery names = (Collection<UUID> players) -> Map.of(MEMBER, "Member");
        HypixelNetworthProperties properties = new HypixelNetworthProperties(Duration.ofMinutes(2), 5, 300,
                Duration.ofMinutes(10), Duration.ofSeconds(10), Duration.ofMinutes(5), 1);
        return new HypixelNetworthService(hypixel, () -> availability, feeds, reader, bazaar, grants, names, clock,
                properties, Runnable::run);
    }

    @Test
    void firstCallIsPendingThenTheValuesAreServedFromMemoryForTwoMinutes() {
        HypixelNetworthService service = service();
        NetworthApiResponse pending = service.networth(PLAYER, PROFILE);
        assertThat(pending.status()).isEqualTo(NetworthApi.PENDING);
        assertThat(pending.retryAfter()).isEqualTo(HypixelNetworthService.PENDING_RETRY_SECONDS);
        assertThat(requests).containsExactly("profiles", "museum");

        NetworthApiResponse ready = service.networth(PLAYER, PROFILE);
        assertThat(ready.status()).isEqualTo(NetworthApi.READY);
        assertThat(ready.profileName()).isEqualTo("Mango");
        assertThat(ready.fetchedAt()).isEqualTo(clock.millis());
        assertThat(ready.expiresAt()).isEqualTo(clock.millis() + Duration.ofMinutes(2).toMillis());
        assertThat(ready.memberCount()).isEqualTo(2);
        // every member is listed; the one who doesn't share with the player is not for comparison
        assertThat(ready.members()).extracting(NetworthApiMemberDto::member)
                .containsExactly(PLAYER.toString(), MEMBER.toString());
        assertThat(ready.members()).extracting(NetworthApiMemberDto::shared).containsExactly(true, false);
        NetworthApiMemberDto self = ready.members().getFirst();
        assertThat(self.self()).isTrue();
        assertThat(self.pets()).extracting(p -> p.type()).containsExactly("BEE");
        assertThat(category(ready.members().get(1), NetworthCategories.PURSE).values().valueBo()).isEqualTo(10.0);
        assertThat(category(self, NetworthCategories.PURSE).values().valueBo()).isEqualTo(123456.7);
        assertThat(category(self, NetworthCategories.MUSEUM).state()).isEqualTo(NetworthApi.STATE_OK);
        assertThat(category(self, NetworthCategories.SACKS).values().valueIb()).isEqualTo(300 * 3.0);

        clock.advance(Duration.ofSeconds(119));
        assertThat(service.networth(PLAYER, PROFILE).status()).isEqualTo(NetworthApi.READY);
        assertThat(requests).hasSize(2);
        clock.advance(Duration.ofSeconds(1));
        assertThat(service.networth(PLAYER, PROFILE).status()).isEqualTo(NetworthApi.PENDING);
        assertThat(requests).hasSize(4);
    }

    @Test
    void coopMembersReuseTheFetchAndSeeOnlyWhoSharesWithThem() {
        HypixelNetworthService service = service();
        service.networth(PLAYER, PROFILE);
        sharing.put(MEMBER, List.of(PLAYER));

        NetworthApiResponse member = service.networth(MEMBER, PROFILE);
        assertThat(member.status()).isEqualTo(NetworthApi.READY);
        assertThat(requests).hasSize(2);
        assertThat(member.members()).extracting(NetworthApiMemberDto::member)
                .containsExactly(MEMBER.toString(), PLAYER.toString());
        assertThat(member.members().getFirst().name()).isEqualTo("Member");
        assertThat(member.members()).extracting(NetworthApiMemberDto::shared).containsExactly(true, true);
        // the member's inventory API is off: hidden, not 0
        assertThat(category(member.members().getFirst(), NetworthCategories.INVENTORY).state())
                .isEqualTo(NetworthApi.STATE_API_OFF);
        assertThat(category(member.members().getFirst(), NetworthCategories.INVENTORY).values()).isNull();
    }

    @Test
    void aPlayerNotOnTheProfileGetsNotFoundAndIsHeld() {
        HypixelNetworthService service = service();
        service.networth(STRANGER, PROFILE);
        NetworthApiResponse notFound = service.networth(STRANGER, PROFILE);
        assertThat(notFound.status()).isEqualTo(NetworthApi.UNAVAILABLE);
        assertThat(notFound.reason()).isEqualTo(NetworthApi.REASON_NOT_FOUND);
        assertThat(requests).containsExactly("profiles"); // no museum for a profile that isn't theirs
        clock.advance(Duration.ofSeconds(9));
        assertThat(service.networth(STRANGER, PROFILE).reason()).isEqualTo(NetworthApi.REASON_NOT_FOUND);
        assertThat(requests).hasSize(1);

        // a profile computed for a member is never served to someone Hypixel doesn't list on it
        service.networth(PLAYER, PROFILE);
        clock.advance(Duration.ofSeconds(2));
        assertThat(service.networth(STRANGER, PROFILE).status()).isEqualTo(NetworthApi.PENDING);
    }

    @Test
    void throttledKeyIsReportedAndHeldUntilTheRetryTime() {
        HypixelNetworthService service = service();
        profiles = uuid -> new HypixelFetch.Unavailable(HypixelAvailability.THROTTLED, 40);
        service.networth(PLAYER, PROFILE);
        NetworthApiResponse throttled = service.networth(PLAYER, PROFILE);
        assertThat(throttled.reason()).isEqualTo(NetworthApi.REASON_THROTTLED);
        assertThat(throttled.retryAfter()).isEqualTo(40);
        clock.advance(Duration.ofSeconds(39));
        service.networth(PLAYER, PROFILE);
        assertThat(requests).hasSize(1);
        clock.advance(Duration.ofSeconds(1));
        profiles = uuid -> new HypixelFetch.Ok(profilesBody);
        service.networth(PLAYER, PROFILE);
        assertThat(service.networth(PLAYER, PROFILE).status()).isEqualTo(NetworthApi.READY);
    }

    @Test
    void museumWithoutBudgetIsNotFetchedButTheRestIsThere() {
        museum = new HypixelFetch.Unavailable(HypixelAvailability.THROTTLED, 10);
        HypixelNetworthService service = service();
        service.networth(PLAYER, PROFILE);
        NetworthApiResponse ready = service.networth(PLAYER, PROFILE);
        assertThat(ready.status()).isEqualTo(NetworthApi.READY);
        assertThat(category(ready.members().getFirst(), NetworthCategories.MUSEUM).state())
                .isEqualTo(NetworthApi.STATE_NOT_FETCHED);
    }

    @Test
    void withoutPricesNothingIsAskedFromHypixel() {
        pricesLoaded = false;
        HypixelNetworthService service = service();
        service.networth(PLAYER, PROFILE);
        NetworthApiResponse response = service.networth(PLAYER, PROFILE);
        assertThat(response.reason()).isEqualTo(NetworthApi.REASON_NO_PRICES);
        assertThat(response.retryAfter()).isEqualTo(HypixelNetworthService.NO_PRICES_RETRY_SECONDS);
        assertThat(requests).isEmpty();
    }

    @Test
    void withoutKeyTheViewIsOff() {
        availability = HypixelAvailability.DISABLED;
        NetworthApiResponse response = service().networth(PLAYER, PROFILE);
        assertThat(response.status()).isEqualTo(NetworthApi.UNAVAILABLE);
        assertThat(response.reason()).isEqualTo(NetworthApi.REASON_DISABLED);
        assertThat(requests).isEmpty();
    }

    @Test
    void forgetDropsWhatIsInMemory() {
        HypixelNetworthService service = service();
        service.networth(PLAYER, PROFILE);
        service.forget(MEMBER);
        assertThat(service.networth(PLAYER, PROFILE).status()).isEqualTo(NetworthApi.PENDING);
        assertThat(requests).hasSize(4);
    }

    @Test
    void aPlayerStartsAtMostFiveFetchesPerWindow() {
        HypixelNetworthService service = service();
        for (int i = 0; i < 5; i++) {
            service.networth(PLAYER, PROFILE);
            service.forget(PLAYER);
        }
        assertThatThrownBy(() -> service.networth(PLAYER, PROFILE)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status()).isEqualTo(ApiException.Status.TOO_MANY_REQUESTS);
    }

    private static NetworthApiCategoryDto category(NetworthApiMemberDto member, String category) {
        return member.categories().stream().filter(c -> c.category().equals(category)).findFirst().orElseThrow();
    }
}
