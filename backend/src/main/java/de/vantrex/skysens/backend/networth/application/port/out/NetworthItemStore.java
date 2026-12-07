package de.vantrex.skysens.backend.networth.application.port.out;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.networth.domain.ItemChange;
import de.vantrex.skysens.backend.networth.domain.ItemFilter;
import de.vantrex.skysens.backend.networth.domain.StoredItem;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The current item set ({@code networth_item}). */
public interface NetworthItemStore {

    /** Inserts or replaces the item ({@code ADD}, {@code UPDATE}); its {@code last_seq} becomes the change's reading. */
    void upsert(UUID player, UUID profile, ItemChange change, Instant at);

    /** Removes the item ({@code REMOVE}); a missing item is no error. */
    void remove(UUID player, UUID profile, String identity);

    /** Deletes the items whose {@code last_seq} is not {@code seq} (after a full list). Returns the count. */
    int retainReading(UUID player, UUID profile, long seq);

    /** Priced items of the owners on the profile, sorted by the filter's value (descending), paged. */
    List<StoredItem> page(List<UUID> owners, UUID profile, ItemFilter filter, int limit, int offset);

    /** How many priced items {@link #page} pages through. */
    long count(List<UUID> owners, UUID profile, ItemFilter filter);

    /** Unpriced items of the owners on the profile (container filter only), by name, at most {@code limit}. */
    List<StoredItem> unpriced(List<UUID> owners, UUID profile, ItemFilter filter, int limit);

    /** Deletes the player's items of the profile filter. */
    void delete(UUID player, ProfileFilter filter);
}
