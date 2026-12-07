package de.vantrex.skysens.client.skyblock.networth;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * The latest reading of one container. Field names are persisted (store files).
 *
 * @param key    the container key, e.g. {@code ENDER_CHEST_3}, {@code SACK_MINING}, {@code INVENTORY}; persisted
 * @param kind   what kind of container it is
 * @param title  the menu title without formatting ("" for the inventory and armor)
 * @param items  the items, in slot order
 * @param readAt when the container was last seen (epoch millis): the last menu reading, also if nothing changed. Sack
 *               chat deltas don't move it
 * @param source a {@link de.vantrex.skysens.shared.bi.event.NetworthSources} value
 */
public record ContainerSnapshot(@NotNull String key, @NotNull ContainerKind kind, @NotNull String title,
                                @NotNull List<ItemSnapshot> items, long readAt, @NotNull String source) {

    public ContainerSnapshot {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /** Same content, seen again at {@code time}. */
    public ContainerSnapshot seenAt(long time) {
        return new ContainerSnapshot(this.key, this.kind, this.title, this.items, time, this.source);
    }
}
