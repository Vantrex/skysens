package de.vantrex.skysens.backend.auth.adapter.out.mojang;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.vantrex.skysens.backend.auth.application.port.out.SessionServerException;
import de.vantrex.skysens.backend.auth.domain.MojangProfile;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The hasJoined call against a mocked HTTP server; no real Mojang requests. */
class MojangSessionClientTest {

    private static final String URL =
            "https://sessionserver.example/session/minecraft/hasJoined?username=Notch&serverId=abc123";

    private MockRestServiceServer server;
    private MojangSessionClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://sessionserver.example");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new MojangSessionClient(builder.build());
    }

    @Test
    void joinedReturnsProfile() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\","
                        + "\"properties\":[{\"name\":\"textures\",\"value\":\"x\"}]}", MediaType.APPLICATION_JSON));

        Optional<MojangProfile> profile = client.hasJoined("Notch", "abc123");

        assertThat(profile).contains(
                new MojangProfile(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5"), "Notch"));
        server.verify();
    }

    @Test
    void notJoinedIsEmpty() {
        server.expect(requestTo(URL)).andRespond(withNoContent());
        assertThat(client.hasJoined("Notch", "abc123")).isEmpty();
    }

    @Test
    void serverErrorThrows() {
        server.expect(requestTo(URL)).andRespond(withServerError());
        assertThatThrownBy(() -> client.hasJoined("Notch", "abc123")).isInstanceOf(SessionServerException.class);
    }

    @Test
    void malformedAnswerThrows() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"id\":\"nope\",\"name\":\"Notch\"}",
                MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.hasJoined("Notch", "abc123")).isInstanceOf(SessionServerException.class);
    }

    @Test
    void malformedDashedIdThrows() {
        // 36 characters, but not a UUID: must become a SessionServerException (502), not an unhandled 500.
        server.expect(requestTo(URL)).andRespond(withSuccess(
                "{\"id\":\"zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz\",\"name\":\"Notch\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.hasJoined("Notch", "abc123")).isInstanceOf(SessionServerException.class);
    }

    @Test
    void parseUndashedUuid() {
        assertThat(MojangSessionClient.parseUndashedUuid("069a79f444e94726a5befca90e38aaf5"))
                .isEqualTo(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5"));
    }
}
