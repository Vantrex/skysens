package de.vantrex.skysens.backend.prices.adapter.out.json;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.vantrex.skysens.backend.prices.application.port.out.PriceFeedEncoder;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The feeds' JSON with Jackson: compact, map keys sorted (equal content gives equal bytes whatever order the source
 * used), {@code null} values left out.
 */
@Component
class JacksonPriceFeedEncoder implements PriceFeedEncoder {

    private final JsonMapper json = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .changeDefaultPropertyInclusion(inclusion -> inclusion
                    .withValueInclusion(JsonInclude.Include.NON_NULL)
                    .withContentInclusion(JsonInclude.Include.NON_NULL))
            .build();

    @Override
    public byte[] market(Map<String, Double> prices) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(prices.size() * 32);
        try (JsonGenerator generator = json.createGenerator(out)) {
            generator.writeStartObject();
            for (Map.Entry<String, Double> entry : new TreeMap<>(prices).entrySet()) {
                generator.writeName(entry.getKey());
                double price = entry.getValue();
                // Whole numbers as integers, as in the source (most prices are whole coins).
                if (price == Math.rint(price) && Math.abs(price) < 1e15) {
                    generator.writeNumber((long) price);
                } else {
                    generator.writeNumber(price);
                }
            }
            generator.writeEndObject();
        }
        return out.toByteArray();
    }

    @Override
    public byte[] catalogItems(Map<String, NetworthCatalogItem> items) {
        return json.writeValueAsBytes(items);
    }

    @Override
    public byte[] catalog(NetworthCatalogResponse response) {
        return json.writeValueAsBytes(response);
    }
}
