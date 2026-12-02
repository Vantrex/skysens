package de.vantrex.skysens.client.skyblock.event;

import de.vantrex.skysens.client.core.event.SkysensEvent;
import lombok.Data;
import org.jetbrains.annotations.NotNull;

/**
 * Fired by {@code CoopMemberTracker} when a member was removed or kicked from the co-op of the current profile: a name appeared in
 * or vanished from the tab list widget since its last reading. Not fired for the first reading after start, rejoin or
 * profile change (that restores what was already there).
 */
@Data
public final class CoopMemberRemoveEvent implements SkysensEvent {

    private final @NotNull String member;

}
