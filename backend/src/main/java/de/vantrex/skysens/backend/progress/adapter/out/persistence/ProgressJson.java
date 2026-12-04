package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import java.util.List;

/**
 * The stored JSON of a {@code skyblock_progress} row. Its field names (and those of {@link SkyblockProfile}) are
 * persisted: a change that can't read old rows raises {@link #VERSION}; rows of another version are treated as missing
 * (they are a cache and get fetched again).
 *
 * @param v        format version
 * @param profiles the player's profiles
 */
record ProgressJson(int v, List<SkyblockProfile> profiles) {

    static final int VERSION = 1;
}
