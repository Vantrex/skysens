package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import de.vantrex.skysens.client.skyblock.networth.ContainerKind;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

/**
 * Fired by {@code NetworthSnapshotStore} when the content of a container (or the purse) changed: a menu reading with
 * other items, an inventory change, a sack chat delta. Not fired when a container was only seen again unchanged.
 * Client thread.
 */
@Data
public final class NetworthSnapshotChangedEvent implements SkysensEvent {

    /** The container key, e.g. {@code ENDER_CHEST_3}, or the scalar's kind name ({@code PURSE}). */
    private final @NotNull String key;
    private final @NotNull ContainerKind kind;

}
