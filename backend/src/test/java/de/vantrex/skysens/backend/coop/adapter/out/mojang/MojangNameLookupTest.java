package de.vantrex.skysens.backend.coop.adapter.out.mojang;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.coop.application.port.out.NameLookup;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The Mojang name lookup against a mocked HTTP server; no real Mojang requests. */
class MojangNameLookupTest {

    private static final String BASE = "https://api.mojang.example";
    private static final UUID NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    private MockRestServiceServer server;
    private MutableClock clock;
    private MojangNameLookup lookup;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"));
        lookup = new MojangNameLookup(builder.build(), clock, Duration.ofHours(1).toMillis());
    }

    @Test
    void resolvesCachesAndSkipsUnknownNames() {
        server.expect(once(), requestTo(BASE + "/users/profiles/minecraft/notch")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(BASE + "/users/profiles/minecraft/Nobody_42"))
                .andRespond(withResourceNotFound());

        Map<String, CoopMember> first = lookup.resolve(List.of("notch", "Nobody_42"));
        // cached, also the "no such account" answer and in another case: no second request
        Map<String, CoopMember> second = lookup.resolve(List.of("NOTCH", "nobody_42"));

        assertThat(first).containsExactly(Map.entry("notch", new CoopMember(NOTCH, "Notch")));
        assertThat(second).containsExactly(Map.entry("NOTCH", new CoopMember(NOTCH, "Notch")));
        server.verify();
    }

    @Test
    void expiredEntriesAreLookedUpAgain() {
        server.expect(requestTo(BASE + "/users/profiles/minecraft/Notch")).andRespond(withResourceNotFound());
        server.expect(requestTo(BASE + "/users/profiles/minecraft/Notch"))
                .andRespond(withSuccess("{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"}",
                        MediaType.APPLICATION_JSON));
        assertThat(lookup.resolve(List.of("Notch"))).isEmpty();
        clock.advance(Duration.ofHours(2));
        assertThat(lookup.resolve(List.of("Notch"))).containsKey("Notch");
        server.verify();
    }

    @Test
    void serverErrorAndRateLimitAreUnavailableAndNotCached() {
        server.expect(requestTo(BASE + "/users/profiles/minecraft/Notch")).andRespond(withServerError());
        server.expect(requestTo(BASE + "/users/profiles/minecraft/Notch"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThatThrownBy(() -> lookup.resolve(List.of("Notch")))
                .isInstanceOf(NameLookup.LookupUnavailableException.class);
        assertThatThrownBy(() -> lookup.resolve(List.of("Notch")))
                .isInstanceOf(NameLookup.LookupUnavailableException.class);
        server.verify();
    }
}
