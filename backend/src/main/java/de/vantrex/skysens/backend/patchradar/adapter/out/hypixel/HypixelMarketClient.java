package de.vantrex.skysens.backend.patchradar.adapter.out.hypixel;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import de.vantrex.skysens.backend.patchradar.application.port.out.MarketSource;
import de.vantrex.skysens.backend.patchradar.domain.BazaarMarket;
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
 * Hypixel's public bazaar resource with the weekly volumes ({@code quick_status}), which networth's bazaar client
 * leaves out. Keyless: no {@code API-Key} header, so it costs nothing of the key's budget and sends no secret.
 */
@Component
class HypixelMarketClient implements MarketSource {

    static final String PATH = "/v2/skyblock/bazaar";

    private final RestClient restClient;
    private final JsonMapper json = JsonMapper.builder().build();

    @Autowired
    HypixelMarketClient(@Value("${skysens.hypixel.base-url:https://api.hypixel.net}") String baseUrl) {
        this(createRestClient(baseUrl));
    }

    HypixelMarketClient(RestClient restClient) {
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
    public BazaarMarket load() {
        try {
            return restClient.get().uri(PATH).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status != 200) {
                    throw new IllegalStateException("bazaar answered " + status);
                }
                try (InputStream body = response.getBody()) {
                    return parse(body);
                }
            });
        } catch (RestClientException e) {
            Throwable cause = e.getCause() instanceof IOException io ? io : e;
            throw new IllegalStateException("bazaar failed: " + cause.getClass().getSimpleName(), e);
        }
    }

    BazaarMarket parse(InputStream body) {
        BazaarBody parsed;
        try {
            parsed = json.readValue(body, BazaarBody.class);
        } catch (JacksonException e) {
            throw new IllegalStateException("bazaar answer unreadable", e);
        }
        if (parsed == null || !Boolean.TRUE.equals(parsed.success()) || parsed.products() == null) {
            throw new IllegalStateException("bazaar answered without success or products");
        }
        Map<String, BazaarMarket.Product> products = new HashMap<>();
        parsed.products().forEach((id, product) -> {
            if (id != null && product != null) {
                QuickStatus quick = product.quickStatus();
                // sell_summary holds the buy orders (highest first), buy_summary the sell offers (lowest first)
                products.put(id, new BazaarMarket.Product(top(product.buySummary()), top(product.sellSummary()),
                        quick == null ? 0 : positive(quick.buyMovingWeek()),
                        quick == null ? 0 : positive(quick.sellMovingWeek())));
            }
        });
        return new BazaarMarket(products);
    }

    private static double top(List<Order> orders) {
        if (orders == null || orders.isEmpty() || orders.getFirst() == null) {
            return 0;
        }
        return positive(orders.getFirst().pricePerUnit());
    }

    private static double positive(Double value) {
        return value != null && Double.isFinite(value) && value > 0 ? value : 0;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record BazaarBody(Boolean success, Map<String, Product> products) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Product(@JsonProperty("sell_summary") List<Order> sellSummary,
            @JsonProperty("buy_summary") List<Order> buySummary,
            @JsonProperty("quick_status") QuickStatus quickStatus) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Order(Double pricePerUnit) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record QuickStatus(Double buyMovingWeek, Double sellMovingWeek) {
    }
}
