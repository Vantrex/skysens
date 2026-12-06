package de.vantrex.skysens.backend.prices.application.port.in;

import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import java.util.Optional;

/** The copy of a price feed that is served ({@code GET /prices/market}, {@code GET /prices/catalog}). */
public interface PriceFeedQuery {

    /** The current copy, or empty while there has never been a good download. */
    Optional<PriceFeed> current(PriceFeedName name);
}
