package de.vantrex.skysens.backend.networth.application.port.out;

import de.vantrex.skysens.backend.networth.domain.api.BazaarQuotes;

/** Hypixel's public bazaar resource ({@code /v2/skyblock/bazaar}, no key, no request budget). */
public interface BazaarSource {

    /**
     * The current top prices of every product.
     *
     * @throws BazaarUnavailableException if they can't be loaded now
     */
    BazaarQuotes load();

    /** The bazaar couldn't be loaded. */
    class BazaarUnavailableException extends RuntimeException {
        public BazaarUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
