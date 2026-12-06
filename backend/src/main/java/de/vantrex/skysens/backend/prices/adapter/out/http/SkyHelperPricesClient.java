package de.vantrex.skysens.backend.prices.adapter.out.http;

import de.vantrex.skysens.backend.prices.application.port.out.SkyHelperPrices;
import de.vantrex.skysens.backend.prices.application.service.PriceFeedProperties;
import de.vantrex.skysens.backend.prices.domain.PriceSourceException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * SkyHelper's {@code pricesV2.json} from GitHub. Only a flat JSON object of numbers is accepted; anything else (an
 * error page, a nested object, a string value, trailing content) fails the whole download.
 */
@Component
class SkyHelperPricesClient implements SkyHelperPrices {

    static final String SOURCE = "SkyHelper prices";

    private final RestClient restClient;
    private final String url;
    private final long maxBytes;
    private final JsonMapper json = JsonMapper.builder().build();

    @Autowired
    SkyHelperPricesClient(PriceFeedProperties properties) {
        this(FeedHttp.restClient(properties), properties.marketUrl(), properties.maxBodyBytes());
    }

    SkyHelperPricesClient(RestClient restClient, String url, long maxBytes) {
        this.restClient = restClient;
        this.url = url;
        this.maxBytes = maxBytes;
    }

    @Override
    public Map<String, Double> download() {
        return FeedHttp.get(restClient, url, SOURCE, maxBytes, this::parse);
    }

    Map<String, Double> parse(InputStream body) {
        Map<String, Double> prices = new LinkedHashMap<>();
        try (JsonParser parser = json.createParser(body)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw notFlat();
            }
            JsonToken token;
            while ((token = parser.nextToken()) == JsonToken.PROPERTY_NAME) {
                String id = parser.currentName();
                JsonToken value = parser.nextToken();
                if (value != JsonToken.VALUE_NUMBER_INT && value != JsonToken.VALUE_NUMBER_FLOAT) {
                    throw notFlat();
                }
                prices.put(id, parser.getDoubleValue());
            }
            if (token != JsonToken.END_OBJECT || parser.nextToken() != null) {
                throw notFlat();
            }
        } catch (JacksonException e) {
            throw new PriceSourceException(SOURCE + " answer unreadable", e);
        }
        return prices;
    }

    private static PriceSourceException notFlat() {
        return new PriceSourceException(SOURCE + " answer is not a flat id -> number object");
    }
}
