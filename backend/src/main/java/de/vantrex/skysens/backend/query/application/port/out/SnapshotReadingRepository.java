package de.vantrex.skysens.backend.query.application.port.out;

import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.SnapshotReading;
import java.util.List;

/** SNAPSHOT readings of the {@code event} table, see {@code SnapshotReadingsQuery}. */
public interface SnapshotReadingRepository {

    List<SnapshotReading> newest(EventScope scope);

    List<SnapshotReading> newestPerSlice(EventScope scope);
}
