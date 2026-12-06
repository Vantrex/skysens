package de.vantrex.skysens.backend.prices.domain;

/**
 * A download failed or its answer was unusable (status, timeout, not the expected JSON). The message names the
 * source and the reason only; it is logged, never sent to a client.
 */
public class PriceSourceException extends RuntimeException {

    public PriceSourceException(String message) {
        super(message);
    }

    public PriceSourceException(String message, Throwable cause) {
        super(message, cause);
    }
}
