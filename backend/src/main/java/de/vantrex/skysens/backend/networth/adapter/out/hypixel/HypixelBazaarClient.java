package de.vantrex.skysens.backend.networth.adapter.out.hypixel;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import de.vantrex.skysens.backend.networth.application.port.out.BazaarSource;
import de.vantrex.skysens.backend.networth.domain.api.BazaarQuotes;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hypixel's public bazaar resource {@code /v2/skyblock/bazaar}. Keyless: no {@code API-Key} header, so it costs
 * nothing of the key's budget and sends no secret.
 */
@Component
class HypixelBazaarClient implements BazaarSource {

    static final String PATH = "/v2/skyblock/bazaar";

    private final RestClient restClient;
    private final JsonMapper json = JsonMapper.builder().build();

    @Autowired
    HypixelBazaarClient(@Value("${skysens.hypixel.base-url:https://api.hypixel.net}") String baseUrl) {
        this(createRestClient(baseUrl));
    }

    HypixelBazaarClient(RestClient restClient) {
        this.restClient = restClient;
    }

    private static RestClient createRestClient(String baseUrl) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(20));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    @Override
    public BazaarQuotes load() {
        try {
            return restClient.get().uri(PATH).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status != 200) {
                    throw new BazaarUnavailableException("bazaar answered " + status, null);
                }
                try (InputStream body = response.getBody()) {
                    return parse(body);
                }
            });
        } catch (RestClientException e) {
            Throwable cause = e.getCause() instanceof IOException io ? io : e;
            throw new BazaarUnavailableException("bazaar failed: " + cause.getClass().getSimpleName(), e);
        }
    }

    BazaarQuotes parse(InputStream body) {
        BazaarBody parsed;
        try {
            parsed = json.readValue(body, BazaarBody.class);
        } catch (JacksonException e) {
            throw new BazaarUnavailableException("bazaar answer unreadable", e);
        }
        if (parsed == null || !Boolean.TRUE.equals(parsed.success()) || parsed.products() == null) {
            throw new BazaarUnavailableException("bazaar answered without success or products", null);
        }
        Map<String, BazaarQuotes.Quote> quotes = new HashMap<>();
        parsed.products().forEach((id, product) -> {
            if (id != null && product != null) {
                // sell_summary holds the buy orders (highest first), buy_summary the sell offers (lowest first)
                quotes.put(id, new BazaarQuotes.Quote(top(product.sellSummary()), top(product.buySummary())));
            }
        });
        return new BazaarQuotes(quotes);
    }

    private static double top(List<Order> orders) {
        if (orders == null || orders.isEmpty() || orders.getFirst() == null
                || orders.getFirst().pricePerUnit() == null) {
            return 0;
        }
        double price = orders.getFirst().pricePerUnit();
        return Double.isFinite(price) && price > 0 ? price : 0;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record BazaarBody(Boolean success, Map<String, Product> products) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Product(@JsonProperty("sell_summary") List<Order> sellSummary,
            @JsonProperty("buy_summary") List<Order> buySummary) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Order(Double pricePerUnit) {
    }
}
