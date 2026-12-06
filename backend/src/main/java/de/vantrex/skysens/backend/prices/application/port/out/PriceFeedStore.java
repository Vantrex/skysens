package de.vantrex.skysens.backend.prices.application.port.out;

import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import java.util.Optional;

/** The last good copy of each feed, kept across restarts ({@code price_feed}). */
public interface PriceFeedStore {

    /** The stored copy, or empty if there is none or it can't be read. */
    Optional<PriceFeed> load(PriceFeedName name);

    /** Replaces the stored copy of {@code feed.name()}. */
    void save(PriceFeed feed);
}
