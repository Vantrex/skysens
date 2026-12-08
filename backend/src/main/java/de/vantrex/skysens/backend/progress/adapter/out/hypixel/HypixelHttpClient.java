package de.vantrex.skysens.backend.progress.adapter.out.hypixel;

import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi;
import de.vantrex.skysens.backend.progress.application.service.HypixelProperties;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.RateLimitInfo;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Hypixel API over HTTP. The key goes only into the {@code API-Key} header of the keyed request, never into a URL,
 * a log line or an exception message. Bodies are read with Jackson into records that hold only the needed fields (a
 * profiles answer is several MB of inventories that are skipped), see {@link HypixelJson}. The tree requests
 * ({@link #profilesTree}, {@link #museumTree}) read the whole answer for networth's API view.
 */
@Component
class HypixelHttpClient implements HypixelApi {

    static final String API_KEY_HEADER = "API-Key";
    private static final TypeReference<LinkedHashMap<String, Object>> TREE = new TypeReference<>() {
    };

    private final RestClient restClient;
    private final JsonMapper json;
    private final String apiKey;

    @Autowired
    HypixelHttpClient(HypixelProperties properties) {
        this(createRestClient(properties), properties.apiKey());
    }

    HypixelHttpClient(RestClient restClient, String apiKey) {
        this.restClient = restClient;
        this.json = JsonMapper.builder().build();
        this.apiKey = apiKey == null ? "" : apiKey;
    }

    private static RestClient createRestClient(HypixelProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(requestFactory).build();
    }

    @Override
    public boolean configured() {
        return !apiKey.isEmpty();
    }

    @Override
    public ProfilesResult profiles(UUID player) {
        if (!configured()) {
            throw new IllegalStateException("No Hypixel API key configured");
        }
        try {
            return restClient.get()
                    .uri("/v2/skyblock/profiles?uuid={uuid}", player.toString())
                    .header(API_KEY_HEADER, apiKey)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        RateLimitInfo rateLimit = rateLimit(response.getHeaders());
                        if (status == 200) {
                            try (InputStream body = response.getBody()) {
                                HypixelJson.ProfilesBody parsed = json.readValue(body, HypixelJson.ProfilesBody.class);
                                if (parsed == null || !Boolean.TRUE.equals(parsed.success())) {
                                    return new ProfilesResult.Unreachable("answer without success", rateLimit);
                                }
                                return new ProfilesResult.Ok(HypixelJson.profiles(parsed, player), rateLimit);
                            } catch (JacksonException | IllegalArgumentException e) {
                                return new ProfilesResult.Unreachable("unreadable answer", rateLimit);
                            }
                        }
                        return failure(status, response.getBody(), rateLimit);
                    });
        } catch (RestClientException e) {
            return unreachable(e);
        }
    }

    @Override
    public TreeResult profilesTree(UUID player) {
        return tree("/v2/skyblock/profiles?uuid={uuid}", player.toString());
    }

    @Override
    public TreeResult museumTree(UUID profileId) {
        return tree("/v2/skyblock/museum?profile={profile}", profileId.toString());
    }

    /** A keyed request whose whole answer is wanted, read into plain Java ({@code Map}, {@code List}, scalars). */
    private TreeResult tree(String uri, String variable) {
        if (!configured()) {
            throw new IllegalStateException("No Hypixel API key configured");
        }
        try {
            return restClient.get()
                    .uri(uri, variable)
                    .header(API_KEY_HEADER, apiKey)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        RateLimitInfo rateLimit = rateLimit(response.getHeaders());
                        if (status == 200) {
                            try (InputStream body = response.getBody()) {
                                Map<String, Object> parsed = json.readValue(body, TREE);
                                if (parsed == null || !Boolean.TRUE.equals(parsed.get("success"))) {
                                    return new TreeResult.Failed(
                                            new ProfilesResult.Unreachable("answer without success", rateLimit));
                                }
                                return new TreeResult.Ok(parsed, rateLimit);
                            } catch (JacksonException | IllegalArgumentException e) {
                                return new TreeResult.Failed(
                                        new ProfilesResult.Unreachable("unreadable answer", rateLimit));
                            }
                        }
                        return new TreeResult.Failed(failure(status, response.getBody(), rateLimit));
                    });
        } catch (RestClientException e) {
            return new TreeResult.Failed(unreachable(e));
        }
    }

    /** A keyed request's answer other than 200. */
    private ProfilesResult failure(int status, InputStream body, RateLimitInfo rateLimit) {
        if (status == 403) {
            return new ProfilesResult.KeyInvalid(rateLimit);
        }
        if (status == 429) {
            return new ProfilesResult.Throttled(global(body), rateLimit);
        }
        if (status >= 500) {
            return new ProfilesResult.Unreachable("HTTP " + status, rateLimit);
        }
        return new ProfilesResult.Rejected(status, rateLimit);
    }

    /** Timeouts and connection errors; the message names no key (it is only in a header). */
    private static ProfilesResult unreachable(RestClientException e) {
        Throwable cause = e.getCause() instanceof IOException io ? io : e;
        return new ProfilesResult.Unreachable(cause.getClass().getSimpleName(), RateLimitInfo.NONE);
    }

    /** Whether a 429 body says {@code "global": true}; false if it can't be read. */
    private boolean global(InputStream body) {
        try (body) {
            HypixelJson.ThrottleBody parsed = json.readValue(body, HypixelJson.ThrottleBody.class);
            return parsed != null && Boolean.TRUE.equals(parsed.global());
        } catch (JacksonException | IOException e) {
            return false;
        }
    }

    @Override
    public Catalogs catalogs() {
        HypixelJson.CollectionsBody collections = resource("/v2/resources/skyblock/collections",
                HypixelJson.CollectionsBody.class);
        HypixelJson.ItemsBody items = resource("/v2/resources/skyblock/items", HypixelJson.ItemsBody.class);
        return new Catalogs(HypixelJson.categories(collections), HypixelJson.minionTypes(items));
    }

    /** A resource endpoint: no key (they are public, and the key's budget is only for the profiles request). */
    private <T> T resource(String path, Class<T> type) {
        try {
            return restClient.get().uri(path).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status != 200) {
                    throw new HypixelUnavailableException(path + " answered " + status, null);
                }
                try (InputStream body = response.getBody()) {
                    T parsed = json.readValue(body, type);
                    if (parsed == null) {
                        throw new HypixelUnavailableException(path + " answered nothing", null);
                    }
                    return parsed;
                } catch (JacksonException e) {
                    throw new HypixelUnavailableException(path + " answer unreadable", e);
                }
            });
        } catch (RestClientException e) {
            Throwable cause = e.getCause() instanceof IOException io ? io : e;
            throw new HypixelUnavailableException(path + " failed: " + cause.getClass().getSimpleName(), e);
        }
    }

    static RateLimitInfo rateLimit(HttpHeaders headers) {
        return new RateLimitInfo(intHeader(headers, "RateLimit-Limit"), intHeader(headers, "RateLimit-Remaining"),
                intHeader(headers, "RateLimit-Reset"));
    }

    private static Integer intHeader(HttpHeaders headers, String name) {
        String value = headers.getFirst(name);
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
