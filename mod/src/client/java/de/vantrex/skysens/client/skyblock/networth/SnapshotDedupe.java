package de.vantrex.skysens.client.skyblock.networth;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Counts an item with a SkyBlock uuid once: in the container with the newest reading (moved from the ender chest to
 * the inventory: the inventory is newer). Items without a uuid (stackables) are kept everywhere; that is the price of
 * "last seen" containers. Pure, unit tested.
 */
public final class SnapshotDedupe {

    private SnapshotDedupe() {
    }

    /** The containers with every uuid item only in its newest container; ties go to the smaller container key. */
    public static @NotNull List<ContainerSnapshot> dedupe(@NotNull List<ContainerSnapshot> containers) {
        final List<ContainerSnapshot> newestFirst = new ArrayList<>(containers);
        newestFirst.sort(Comparator.comparingLong(ContainerSnapshot::readAt).reversed()
                .thenComparing(ContainerSnapshot::key));
        final Map<String, String> owner = new HashMap<>();
        for (final ContainerSnapshot container : newestFirst) {
            for (final ItemSnapshot item : container.items()) {
                if (item.uuid() != null) {
                    owner.putIfAbsent(item.uuid(), container.key());
                }
            }
        }
        final List<ContainerSnapshot> result = new ArrayList<>(containers.size());
        for (final ContainerSnapshot container : containers) {
            final Set<String> seen = new HashSet<>();
            final List<ItemSnapshot> kept = new ArrayList<>(container.items().size());
            boolean dropped = false;
            for (final ItemSnapshot item : container.items()) {
                final String uuid = item.uuid();
                if (uuid != null && (!container.key().equals(owner.get(uuid)) || !seen.add(uuid))) {
                    dropped = true;
                    continue;
                }
                kept.add(item);
            }
            result.add(dropped ? new ContainerSnapshot(container.key(), container.kind(), container.title(), kept,
                    container.readAt(), container.source()) : container);
        }
        return result;
    }
}
