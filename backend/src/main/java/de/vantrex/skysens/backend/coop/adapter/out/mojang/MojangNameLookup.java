package de.vantrex.skysens.backend.coop.adapter.out.mojang;

import de.vantrex.skysens.backend.coop.application.port.out.NameLookup;
import de.vantrex.skysens.backend.coop.application.service.CoopProperties;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Resolves names with Mojang's public profile API ({@code GET /users/profiles/minecraft/<name>}, no key). Answers,
 * including "no such account", are cached for {@code skysens.coop.lookup-cache-ttl}, so re-sent grants cost no
 * Mojang calls. A co-op has at most 4 other members, so a grant needs at most 4 lookups.
 */
public final class MojangNameLookup implements NameLookup {

    /** The cache is dropped as a whole above this many names (it is only a cache). */
    private static final int MAX_CACHED = 10_000;
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {
    };

    private final RestClient restClient;
    private final Clock clock;
    private final long ttlMillis;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    /** A cached answer; {@code member} null = no such account. */
    private record Cached(CoopMember member, long expiresAt) {
    }

    public MojangNameLookup(CoopProperties properties, Clock clock) {
        this(createRestClient(properties), clock, properties.lookupCacheTtl().toMillis());
    }

    MojangNameLookup(RestClient restClient, Clock clock, long ttlMillis) {
        this.restClient = restClient;
        this.clock = clock;
        this.ttlMillis = ttlMillis;
    }

    private static RestClient createRestClient(CoopProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.lookupTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.lookupTimeout());
        return RestClient.builder().baseUrl(properties.mojangApiUrl()).requestFactory(requestFactory).build();
    }

    @Override
    public Map<String, CoopMember> resolve(Collection<String> names) {
        Map<String, CoopMember> result = new LinkedHashMap<>();
        long now = clock.millis();
        for (String name : names) {
            String key = name.toLowerCase(Locale.ROOT);
            Cached cached = cache.get(key);
            if (cached == null || now >= cached.expiresAt()) {
                cached = new Cached(lookup(name), now + ttlMillis);
                if (cache.size() >= MAX_CACHED) {
                    cache.clear();
                }
                cache.put(key, cached);
            }
            if (cached.member() != null) {
                result.put(name, cached.member());
            }
        }
        return result;
    }

    /** One account, or null if there is none with that name. */
    private CoopMember lookup(String name) {
        try {
            return restClient.get()
                    .uri("/users/profiles/minecraft/{name}", name)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 204 || status == 404) {
                            return null;
                        }
                        if (status != 200) {
                            throw new LookupUnavailableException("Mojang profile lookup answered " + status, null);
                        }
                        Map<String, Object> body = response.bodyTo(JSON_OBJECT);
                        if (body == null || !(body.get("id") instanceof String id)
                                || !(body.get("name") instanceof String canonical)) {
                            throw new LookupUnavailableException("Mojang profile lookup answer has no id/name", null);
                        }
                        return new CoopMember(parseUuid(id), canonical);
                    });
        } catch (RestClientException e) {
            Throwable cause = e.getCause() instanceof IOException io ? io : e;
            throw new LookupUnavailableException("Mojang profile lookup failed: " + cause.getClass().getSimpleName(), e);
        }
    }

    static UUID parseUuid(String id) {
        try {
            if (id.length() == 36) {
                return UUID.fromString(id);
            }
            if (id.length() == 32) {
                return new UUID(Long.parseUnsignedLong(id.substring(0, 16), 16),
                        Long.parseUnsignedLong(id.substring(16), 16));
            }
        } catch (IllegalArgumentException e) {
            throw new LookupUnavailableException("Mojang profile lookup returned an invalid id", e);
        }
        throw new LookupUnavailableException("Mojang profile lookup returned an invalid id", null);
    }
}
