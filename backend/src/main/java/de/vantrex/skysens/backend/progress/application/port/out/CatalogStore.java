package de.vantrex.skysens.backend.progress.application.port.out;

import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.StoredCatalogs;
import java.time.Instant;
import java.util.Optional;

/** The {@code hypixel_resource_cache} table: the collection and minion lists survive restarts. */
public interface CatalogStore {

    Optional<StoredCatalogs> load();

    void save(Catalogs catalogs, Instant fetchedAt);
}
