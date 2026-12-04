package de.vantrex.skysens.backend.status.application.service;

import de.vantrex.skysens.backend.status.application.port.in.StatusQuery;
import de.vantrex.skysens.backend.status.application.port.out.DatabaseProbe;
import org.springframework.stereotype.Service;

/** Backend health for {@code GET /api/status}. */
@Service
public class StatusService implements StatusQuery {

    private final DatabaseProbe database;

    StatusService(DatabaseProbe database) {
        this.database = database;
    }

    @Override
    public boolean databaseUp() {
        return database.ping();
    }
}
