package de.vantrex.skysens.backend.prices.application.port.out;

import de.vantrex.skysens.backend.prices.domain.PriceSourceException;
import java.util.Map;

/** SkyHelper's market prices ({@code pricesV2.json}). */
public interface SkyHelperPrices {

    /**
     * Downloads the current list.
     *
     * @return item id to price, in the source's order
     * @throws PriceSourceException if the download fails or the answer is not a flat JSON object of numbers
     */
    Map<String, Double> download();
}
