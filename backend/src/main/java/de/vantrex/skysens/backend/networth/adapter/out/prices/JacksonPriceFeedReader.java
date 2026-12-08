package de.vantrex.skysens.backend.networth.adapter.out.prices;

import de.vantrex.skysens.backend.networth.application.port.out.PriceFeedReader;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The stored feeds are the bodies {@code /prices/market} and {@code /prices/catalog} serve, gzipped. */
@Component
class JacksonPriceFeedReader implements PriceFeedReader {

    private static final TypeReference<LinkedHashMap<String, Double>> MARKET = new TypeReference<>() {
    };

    private final JsonMapper json = JsonMapper.builder().build();

    @Override
    public Map<String, Double> market(PriceFeed feed) {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(feed.gzip()))) {
            Map<String, Double> prices = json.readValue(in, MARKET);
            if (prices == null) {
                throw new IllegalArgumentException("empty market feed");
            }
            prices.values().removeIf(price -> price == null || !Double.isFinite(price));
            return prices;
        } catch (IOException | JacksonException e) {
            throw new IllegalArgumentException("market feed unreadable", e);
        }
    }

    @Override
    public Map<String, NetworthCatalogItem> catalog(PriceFeed feed) {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(feed.gzip()))) {
            NetworthCatalogResponse catalog = json.readValue(in, NetworthCatalogResponse.class);
            if (catalog == null || catalog.items() == null) {
                throw new IllegalArgumentException("empty catalog feed");
            }
            return catalog.items();
        } catch (IOException | JacksonException e) {
            throw new IllegalArgumentException("catalog feed unreadable", e);
        }
    }
}
