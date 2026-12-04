package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;

/**
 * The stored JSON of a {@code skyblock_profile_cache} row; versioned like {@link ProgressJson}.
 *
 * @param v       format version
 * @param profile the profile
 */
record ProfileCacheJson(int v, SkyblockProfile profile) {

    static final int VERSION = 1;
}
