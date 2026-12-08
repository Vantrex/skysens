package de.vantrex.skysens.backend.networth.application.port.out;

import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import java.util.Map;

/** Reads the prices feature's stored feeds (gzipped JSON) into what the valuation engine needs. */
public interface PriceFeedReader {

    /**
     * SkyHelper's market prices, {@code id -> price}.
     *
     * @throws IllegalArgumentException if the feed can't be read
     */
    Map<String, Double> market(PriceFeed feed);

    /**
     * The networth catalog, {@code id -> item}.
     *
     * @throws IllegalArgumentException if the feed can't be read
     */
    Map<String, NetworthCatalogItem> catalog(PriceFeed feed);
}
