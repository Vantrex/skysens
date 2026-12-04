package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import de.vantrex.skysens.backend.progress.domain.Catalogs;

/**
 * The stored JSON of the {@code catalogs} row of {@code hypixel_resource_cache}; versioned like {@link ProgressJson}.
 *
 * @param v        format version
 * @param catalogs the lists
 */
record CatalogsJson(int v, Catalogs catalogs) {

    static final int VERSION = 1;
}
