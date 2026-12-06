package de.vantrex.skysens.backend.prices.application.port.out;

import de.vantrex.skysens.backend.prices.domain.PriceSourceException;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import java.util.Map;

/** Hypixel's public items resource ({@code /v2/resources/skyblock/items}), keyless. */
public interface HypixelItemsResource {

    /**
     * Downloads the item list, reduced to what the valuation engine needs.
     *
     * @return per item id, in the source's order
     * @throws PriceSourceException if the download fails or the answer is not a successful items list
     */
    Map<String, NetworthCatalogItem> download();
}
