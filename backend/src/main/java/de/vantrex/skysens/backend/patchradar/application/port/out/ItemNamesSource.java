package de.vantrex.skysens.backend.patchradar.application.port.out;

import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import java.util.Map;

/** Reads the item names out of the prices feature's stored catalog feed (Hypixel's items resource). */
public interface ItemNamesSource {

    /**
     * Item id -> display name.
     *
     * @throws IllegalArgumentException if the feed can't be read
     */
    Map<String, String> names(PriceFeed catalog);
}
