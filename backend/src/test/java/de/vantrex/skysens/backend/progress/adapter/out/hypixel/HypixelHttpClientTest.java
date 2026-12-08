package de.vantrex.skysens.backend.progress.adapter.out.hypixel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi.ProfilesResult;
import de.vantrex.skysens.backend.progress.application.service.HypixelProperties;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.RateLimitInfo;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The Hypixel adapter against a mocked HTTP server with the fixtures in {@code hypixel/}; no real Hypixel requests. */
class HypixelHttpClientTest {

    private static final String BASE = "https://api.hypixel.example";
    private static final String KEY = "test-key-not-real";
    private static final UUID PLAYER = UUID.fromString("1f2e3d4c-5b6a-4798-8a7b-6c5d4e3f2a1b");
    private static final String PROFILES_URL = BASE + "/v2/skyblock/profiles?uuid=" + PLAYER;

    private MockRestServiceServer server;
    private HypixelHttpClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HypixelHttpClient(builder.build(), KEY);
    }

    private static HttpHeaders rateLimitHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("RateLimit-Limit", "300");
        headers.add("RateLimit-Remaining", "297");
        headers.add("RateLimit-Reset", "241");
        return headers;
    }

    @Test
    void readsTheFixtureAndSendsTheKeyOnlyAsHeader() {
        server.expect(requestTo(PROFILES_URL)).andExpect(method(HttpMethod.GET))
                .andExpect(header(HypixelHttpClient.API_KEY_HEADER, KEY))
                .andExpect(request -> assertThat(request.getURI().toString()).doesNotContain(KEY))
                .andRespond(withSuccess(new ClassPathResource("hypixel/profiles.json"), MediaType.APPLICATION_JSON)
                        .headers(rateLimitHeaders()));

        ProfilesResult result = client.profiles(PLAYER);

        assertThat(result).isInstanceOf(ProfilesResult.Ok.class);
        assertThat(result.rateLimit()).isEqualTo(new RateLimitInfo(300, 297, 241));
        List<SkyblockProfile> profiles = ((ProfilesResult.Ok) result).profiles();
        // Kiwi is gone: the player's own entry there has a deletion notice
        assertThat(profiles).extracting(SkyblockProfile::name).containsExactly("Lemon", "Apple");

        SkyblockProfile lemon = profiles.getFirst();
        assertThat(lemon.profileId()).isEqualTo(UUID.fromString("5e5e5e5e-5e5e-4e5e-8e5e-5e5e5e5e5e5e"));
        assertThat(lemon.selected()).isTrue();
        assertThat(lemon.gameMode()).isNull();
        assertThat(lemon.minionSlotUpgrades()).isEqualTo(2);
        // D left the co-op (deletion notice): not a member any more
        assertThat(lemon.members()).extracting(SkyblockProfile.Member::uuid).containsExactly(PLAYER,
                UUID.fromString("2a2a2a2a-2a2a-4a2a-8a2a-2a2a2a2a2a2a"),
                UUID.fromString("3c3c3c3c-3c3c-4c3c-8c3c-3c3c3c3c3c3c"));
        SkyblockProfile.Member me = lemon.members().getFirst();
        assertThat(me.collection()).isEqualTo(Map.of("WHEAT", 1200L, "INK_SACK:3", 80L, "COBBLESTONE", 30000L));
        assertThat(me.craftedGenerators()).containsExactly("WHEAT_1", "WHEAT_2", "COBBLESTONE_1");
        assertThat(lemon.members().get(2).collection()).as("Collections API off").isNull();

        SkyblockProfile apple = profiles.get(1);
        assertThat(apple.selected()).isFalse();
        assertThat(apple.gameMode()).isEqualTo("ironman");
        assertThat(apple.minionSlotUpgrades()).isZero();
        assertThat(apple.members().getFirst().craftedGenerators()).isEmpty();
        server.verify();
    }

    @Test
    void playerWithoutProfilesHasAnEmptyList() {
        server.expect(requestTo(PROFILES_URL))
                .andRespond(withSuccess("{\"success\":true,\"profiles\":null}", MediaType.APPLICATION_JSON));
        assertThat(client.profiles(PLAYER)).isEqualTo(new ProfilesResult.Ok(List.of(), RateLimitInfo.NONE));
    }

    @Test
    void mapsHypixelsErrors() {
        server.expect(requestTo(PROFILES_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN)
                .body("{\"success\":false,\"cause\":\"Invalid API key\"}").contentType(MediaType.APPLICATION_JSON));
        server.expect(requestTo(PROFILES_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .body("{\"success\":false,\"cause\":\"Key throttle\",\"throttle\":true,\"global\":true}")
                .contentType(MediaType.APPLICATION_JSON).headers(rateLimitHeaders()));
        server.expect(requestTo(PROFILES_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .body("{\"success\":false,\"cause\":\"Key throttle\",\"throttle\":true}")
                .contentType(MediaType.APPLICATION_JSON));
        server.expect(requestTo(PROFILES_URL)).andRespond(withServerError());
        server.expect(requestTo(PROFILES_URL)).andRespond(withRawStatus(422)
                .body("{\"success\":false,\"cause\":\"Malformed UUID\"}").contentType(MediaType.APPLICATION_JSON));
        server.expect(requestTo(PROFILES_URL))
                .andRespond(withSuccess("{\"success\":false}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(PROFILES_URL)).andRespond(withSuccess("not json", MediaType.APPLICATION_JSON));

        assertThat(client.profiles(PLAYER)).isInstanceOf(ProfilesResult.KeyInvalid.class);
        assertThat(client.profiles(PLAYER))
                .isEqualTo(new ProfilesResult.Throttled(true, new RateLimitInfo(300, 297, 241)));
        assertThat(client.profiles(PLAYER)).isEqualTo(new ProfilesResult.Throttled(false, RateLimitInfo.NONE));
        assertThat(client.profiles(PLAYER)).isInstanceOf(ProfilesResult.Unreachable.class);
        assertThat(client.profiles(PLAYER)).isEqualTo(new ProfilesResult.Rejected(422, RateLimitInfo.NONE));
        assertThat(client.profiles(PLAYER)).isInstanceOf(ProfilesResult.Unreachable.class);
        assertThat(client.profiles(PLAYER)).isInstanceOf(ProfilesResult.Unreachable.class);
        server.verify();
    }

    @Test
    void treeRequestsReadTheWholeAnswerWithTheKeyAsHeader() {
        UUID profile = UUID.fromString("6f6f6f6f-6f6f-4f6f-8f6f-6f6f6f6f6f6f");
        server.expect(requestTo(PROFILES_URL)).andExpect(header(HypixelHttpClient.API_KEY_HEADER, KEY))
                .andRespond(withSuccess(new ClassPathResource("hypixel/profiles.json"), MediaType.APPLICATION_JSON)
                        .headers(rateLimitHeaders()));
        server.expect(requestTo(BASE + "/v2/skyblock/museum?profile=" + profile))
                .andExpect(header(HypixelHttpClient.API_KEY_HEADER, KEY))
                .andRespond(withSuccess("{\"success\":true,\"members\":{}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(PROFILES_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .body("{\"success\":false,\"throttle\":true}").contentType(MediaType.APPLICATION_JSON));
        server.expect(requestTo(PROFILES_URL))
                .andRespond(withSuccess("{\"success\":false}", MediaType.APPLICATION_JSON));

        HypixelApi.TreeResult profiles = client.profilesTree(PLAYER);
        assertThat(profiles.rateLimit()).isEqualTo(new RateLimitInfo(300, 297, 241));
        Map<String, Object> body = ((HypixelApi.TreeResult.Ok) profiles).body();
        assertThat(body.get("profiles")).isInstanceOf(List.class);
        assertThat(((List<?>) body.get("profiles"))).hasSize(3);
        assertThat(client.museumTree(profile)).isInstanceOf(HypixelApi.TreeResult.Ok.class);
        assertThat(client.profilesTree(PLAYER)).isEqualTo(new HypixelApi.TreeResult.Failed(
                new ProfilesResult.Throttled(false, RateLimitInfo.NONE)));
        assertThat(((HypixelApi.TreeResult.Failed) client.profilesTree(PLAYER)).failure())
                .isInstanceOf(ProfilesResult.Unreachable.class);
        server.verify();
    }

    @Test
    void catalogsFromTheResourceFixturesWithoutKey() {
        server.expect(requestTo(BASE + "/v2/resources/skyblock/collections"))
                .andExpect(headerDoesNotExist(HypixelHttpClient.API_KEY_HEADER))
                .andRespond(withSuccess(new ClassPathResource("hypixel/resources-collections.json"),
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/v2/resources/skyblock/items"))
                .andExpect(headerDoesNotExist(HypixelHttpClient.API_KEY_HEADER))
                .andRespond(withSuccess(new ClassPathResource("hypixel/resources-items.json"),
                        MediaType.APPLICATION_JSON));

        Catalogs catalogs = client.catalogs();

        assertThat(catalogs.collections()).extracting(Catalogs.Category::id).containsExactly("FARMING", "MINING");
        Catalogs.CollectionInfo wheat = catalogs.collections().getFirst().items().getFirst();
        assertThat(wheat).isEqualTo(new Catalogs.CollectionInfo("WHEAT", "Wheat",
                List.of(50L, 100L, 250L, 500L, 1000L, 2500L, 10000L, 15000L, 25000L, 50000L, 100000L)));
        assertThat(catalogs.collections().getFirst().items()).extracting(Catalogs.CollectionInfo::id)
                .containsExactly("WHEAT", "INK_SACK:3");
        assertThat(catalogs.minions()).containsExactly(
                new Catalogs.MinionType("COBBLESTONE", "Cobblestone Minion", 12),
                new Catalogs.MinionType("WHEAT", "Wheat Minion", 12));
        server.verify();
    }

    @Test
    void failingResourceIsUnavailable() {
        server.expect(requestTo(BASE + "/v2/resources/skyblock/collections")).andRespond(withServerError());
        assertThatThrownBy(() -> client.catalogs()).isInstanceOf(HypixelApi.HypixelUnavailableException.class);
    }

    @Test
    void withoutKeyNothingIsConfiguredAndThePropertiesNeverPrintTheKey() {
        assertThat(new HypixelHttpClient(RestClient.create(), "").configured()).isFalse();
        assertThat(client.configured()).isTrue();

        HypixelProperties properties = new HypixelProperties(" " + KEY + " ", BASE, Duration.ofSeconds(5),
                Duration.ofSeconds(20), 300, Duration.ofMinutes(5), 0.8, Duration.ofMinutes(60), Duration.ofMinutes(90), 200, 60,
                Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofMinutes(5), Duration.ofHours(1),
                Duration.ofDays(30));
        assertThat(properties.apiKey()).isEqualTo(KEY);
        assertThat(properties.negativeRefresh()).as("never longer than min-refresh").isEqualTo(Duration.ofMinutes(60));
        assertThat(properties.toString()).doesNotContain(KEY).contains("<set>");
    }
}
