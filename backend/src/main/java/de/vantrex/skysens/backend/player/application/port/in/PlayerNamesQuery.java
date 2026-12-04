package de.vantrex.skysens.backend.player.application.port.in;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** The names players had at their last login. */
public interface PlayerNamesQuery {

    /** The known players among {@code players}, with their names; unknown ones are missing from the map. */
    Map<UUID, String> names(Collection<UUID> players);
}
