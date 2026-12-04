package de.vantrex.skysens.backend.auth.application.port.out;

import de.vantrex.skysens.backend.auth.domain.MojangProfile;
import java.util.Optional;

/** Mojang's session server: "did this username call {@code joinServer} with this serverId?". */
public interface SessionServer {

    /**
     * @return the confirmed profile, or empty if Mojang says the player did not join with this serverId
     * @throws SessionServerException if the session server can't be reached or answers unexpectedly
     */
    Optional<MojangProfile> hasJoined(String username, String serverId);
}
