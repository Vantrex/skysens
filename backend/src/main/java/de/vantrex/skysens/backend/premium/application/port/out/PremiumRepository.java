package de.vantrex.skysens.backend.premium.application.port.out;

import java.util.List;
import java.util.UUID;

/** The {@code premium_player} table, read only: premium players are added and removed by hand in the database. */
public interface PremiumRepository {

    boolean isPremium(UUID player);

    /** All premium players, sorted by UUID. */
    List<UUID> all();
}
