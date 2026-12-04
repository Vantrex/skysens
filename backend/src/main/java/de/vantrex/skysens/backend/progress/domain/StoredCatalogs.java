package de.vantrex.skysens.backend.progress.domain;

import java.time.Instant;

/**
 * The collection and minion lists as last loaded from Hypixel, kept in the database so a restart (every deploy) doesn't
 * load them again within their time to live.
 *
 * @param catalogs  the lists
 * @param fetchedAt when they were loaded
 */
public record StoredCatalogs(Catalogs catalogs, Instant fetchedAt) {
}
