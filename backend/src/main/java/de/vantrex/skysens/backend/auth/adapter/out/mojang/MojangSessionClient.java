package de.vantrex.skysens.backend.auth.adapter.out.mojang;

import de.vantrex.skysens.backend.auth.application.port.out.SessionServer;
import de.vantrex.skysens.backend.auth.application.port.out.SessionServerException;
import de.vantrex.skysens.backend.auth.application.service.AuthProperties;
import de.vantrex.skysens.backend.auth.domain.MojangProfile;
import java.net.http.HttpClient;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Calls Mojang's session server {@code hasJoined}: "did this username call {@code joinServer} with this serverId?".
 * This is the only outgoing call of the auth flow; the backend never talks to Hypixel here.
 */
@Component
public class MojangSessionClient implements SessionServer {

    private final RestClient restClient;

    @Autowired
    MojangSessionClient(AuthProperties properties) {
        this(createRestClient(properties));
    }

    MojangSessionClient(RestClient restClient) {
        this.restClient = restClient;
    }

    private static RestClient createRestClient(AuthProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.sessionServerTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.sessionServerTimeout());
        return RestClient.builder()
                .baseUrl(properties.sessionServerUrl())
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * @return the confirmed profile, or empty if Mojang says the player did not join with this serverId
     * @throws SessionServerException if the session server can't be reached or answers unexpectedly
     */
    @Override
    public Optional<MojangProfile> hasJoined(String username, String serverId) {
        ResponseEntity<Map<String, Object>> response;
        try {
            response = restClient.get()
                    .uri(uri -> uri.path("/session/minecraft/hasJoined")
                            .queryParam("username", username)
                            .queryParam("serverId", serverId)
                            .build())
                    .retrieve()
                    .toEntity(new ParameterizedTypeReference<Map<String, Object>>() {
                    });
        } catch (RestClientException e) {
            throw new SessionServerException("Session server request failed: " + e.getClass().getSimpleName(), e);
        }
        if (response.getStatusCode().value() == 204 || response.getBody() == null) {
            return Optional.empty();
        }
        if (response.getStatusCode().value() != 200) {
            throw new SessionServerException("Unexpected session server status " + response.getStatusCode(), null);
        }
        Object id = response.getBody().get("id");
        Object name = response.getBody().get("name");
        if (!(id instanceof String idString) || !(name instanceof String nameString)) {
            throw new SessionServerException("Session server answer has no id/name", null);
        }
        return Optional.of(new MojangProfile(parseUndashedUuid(idString), nameString));
    }

    static UUID parseUndashedUuid(String id) {
        if (id.length() == 36) {
            try {
                return UUID.fromString(id);
            } catch (IllegalArgumentException e) {
                throw new SessionServerException("Session server returned an invalid id", e);
            }
        }
        if (id.length() != 32) {
            throw new SessionServerException("Session server returned an invalid id", null);
        }
        try {
            return new UUID(Long.parseUnsignedLong(id.substring(0, 16), 16),
                    Long.parseUnsignedLong(id.substring(16), 16));
        } catch (NumberFormatException e) {
            throw new SessionServerException("Session server returned an invalid id", e);
        }
    }
}
