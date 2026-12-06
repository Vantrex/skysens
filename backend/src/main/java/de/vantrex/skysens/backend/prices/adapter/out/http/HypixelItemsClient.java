package de.vantrex.skysens.backend.prices.adapter.out.http;

import de.vantrex.skysens.backend.prices.application.port.out.HypixelItemsResource;
import de.vantrex.skysens.backend.prices.application.service.PriceFeedProperties;
import de.vantrex.skysens.backend.prices.domain.PriceSourceException;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import java.io.InputStream;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hypixel's public items resource. Keyless: no {@code API-Key} header, so it costs nothing of the key's budget
 * ({@code progress}) and sends no secret.
 */
@Component
class HypixelItemsClient implements HypixelItemsResource {

    static final String SOURCE = "Hypixel items resource";

    private final RestClient restClient;
    private final String url;
    private final long maxBytes;
    private final JsonMapper json = JsonMapper.builder().build();

    @Autowired
    HypixelItemsClient(PriceFeedProperties properties) {
        this(FeedHttp.restClient(properties), properties.itemsUrl(), properties.maxBodyBytes());
    }

    HypixelItemsClient(RestClient restClient, String url, long maxBytes) {
        this.restClient = restClient;
        this.url = url;
        this.maxBytes = maxBytes;
    }

    @Override
    public Map<String, NetworthCatalogItem> download() {
        return FeedHttp.get(restClient, url, SOURCE, maxBytes, this::parse);
    }

    Map<String, NetworthCatalogItem> parse(InputStream body) {
        HypixelItemsJson.ItemsBody parsed;
        try {
            parsed = json.readValue(body, HypixelItemsJson.ItemsBody.class);
        } catch (JacksonException e) {
            throw new PriceSourceException(SOURCE + " answer unreadable", e);
        }
        if (parsed == null || !Boolean.TRUE.equals(parsed.success()) || parsed.items() == null) {
            throw new PriceSourceException(SOURCE + " answered without success or items");
        }
        return HypixelItemsJson.catalog(parsed.items());
    }
}
