package de.vantrex.skysens.backend.status.application.service;

import de.vantrex.skysens.backend.progress.application.port.in.HypixelStatusQuery;
import de.vantrex.skysens.backend.status.application.port.in.StatusQuery;
import java.util.Locale;
import de.vantrex.skysens.backend.status.application.port.out.DatabaseProbe;
import org.springframework.stereotype.Service;

/** Backend health for {@code GET /api/status}. */
@Service
public class StatusService implements StatusQuery {

    private final DatabaseProbe database;
    private final HypixelStatusQuery hypixel;

    StatusService(DatabaseProbe database, HypixelStatusQuery hypixel) {
        this.database = database;
        this.hypixel = hypixel;
    }

    @Override
    public boolean databaseUp() {
        return database.ping();
    }

    @Override
    public String hypixelApi() {
        return hypixel.hypixelAvailability().name().toLowerCase(Locale.ROOT);
    }
}
