package de.vantrex.skysens.backend.patchradar.application.port.out;

import de.vantrex.skysens.backend.patchradar.domain.BazaarMarket;

/** Hypixel's public bazaar ({@code /v2/skyblock/bazaar}, keyless, no request budget). */
public interface MarketSource {

    /**
     * The current top prices and weekly volumes of every product.
     *
     * @throws RuntimeException if they can't be loaded now
     */
    BazaarMarket load();
}
