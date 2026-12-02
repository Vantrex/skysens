package de.vantrex.skysens.shared.bi.api;

/**
 * Answer to {@code DELETE /me/data}.
 *
 * @param deletedEvents number of events deleted
 */
public record DeleteResult(Long deletedEvents) {
}
