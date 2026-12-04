package de.vantrex.skysens.backend.premium.application.port.in;

import java.util.UUID;

/** Whether a player is premium (rows added by hand in {@code premium_player}). */
public interface PremiumQuery {

    boolean isPremium(UUID player);
}
