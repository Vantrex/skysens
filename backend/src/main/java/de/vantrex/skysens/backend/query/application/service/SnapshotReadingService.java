package de.vantrex.skysens.backend.query.application.service;

import de.vantrex.skysens.backend.query.application.port.in.SnapshotReadingsQuery;
import de.vantrex.skysens.backend.query.application.port.out.SnapshotReadingRepository;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.SnapshotReading;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** SNAPSHOT readings for other features' views (networth); the scope's owners are already resolved. */
@Service
@Transactional(readOnly = true)
public class SnapshotReadingService implements SnapshotReadingsQuery {

    private final SnapshotReadingRepository readings;

    SnapshotReadingService(SnapshotReadingRepository readings) {
        this.readings = readings;
    }

    @Override
    public List<SnapshotReading> newest(EventScope scope) {
        return readings.newest(scope);
    }

    @Override
    public List<SnapshotReading> newestPerSlice(EventScope scope) {
        return readings.newestPerSlice(scope);
    }
}
