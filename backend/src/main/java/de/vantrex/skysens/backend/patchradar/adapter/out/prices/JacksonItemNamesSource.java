package de.vantrex.skysens.backend.patchradar.adapter.out.prices;

import de.vantrex.skysens.backend.patchradar.application.port.out.ItemNamesSource;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** The stored catalog feed is the body {@code /prices/catalog} serves, gzipped: every item of the items resource. */
@Component
class JacksonItemNamesSource implements ItemNamesSource {

    private final JsonMapper json = JsonMapper.builder().build();

    @Override
    public Map<String, String> names(PriceFeed catalog) {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(catalog.gzip()))) {
            NetworthCatalogResponse parsed = json.readValue(in, NetworthCatalogResponse.class);
            if (parsed == null || parsed.items() == null) {
                throw new IllegalArgumentException("empty catalog feed");
            }
            Map<String, String> names = new HashMap<>();
            for (Map.Entry<String, NetworthCatalogItem> entry : parsed.items().entrySet()) {
                if (entry.getValue() != null && entry.getValue().name() != null) {
                    names.put(entry.getKey(), entry.getValue().name());
                }
            }
            return names;
        } catch (IOException | JacksonException e) {
            throw new IllegalArgumentException("catalog feed unreadable", e);
        }
    }
}
