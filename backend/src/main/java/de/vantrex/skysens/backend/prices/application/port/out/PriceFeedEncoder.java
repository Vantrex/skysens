package de.vantrex.skysens.backend.prices.application.port.out;

import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import java.util.Map;

/** Writes the feeds' JSON bodies (UTF-8). Equal input gives equal bytes, so the bytes can be hashed for the ETag. */
public interface PriceFeedEncoder {

    /** The market body: a flat JSON object {@code id -> price}, whole numbers without a fraction. */
    byte[] market(Map<String, Double> prices);

    /** The catalog items alone, for the content hash. */
    byte[] catalogItems(Map<String, NetworthCatalogItem> items);

    /** The catalog body. */
    byte[] catalog(NetworthCatalogResponse response);
}
