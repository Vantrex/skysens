package de.vantrex.skysens.backend.query.application.port.in;

import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.SnapshotReading;
import java.util.List;

/**
 * SNAPSHOT readings of a scope's types, for features that build their own views of value held over time (networth).
 * The scope comes from {@link ResolveScopeUseCase}, so its owners are the access decision; the scope's type filters
 * select the types (exact types or prefixes), its attribute filter applies as everywhere.
 */
public interface SnapshotReadingsQuery {

    /** The newest SNAPSHOT per member, type and key in the scope (its range included), with attributes. */
    List<SnapshotReading> newest(EventScope scope);

    /**
     * The newest SNAPSHOT per member, type, key and 15-minute UTC slice
     * ({@link de.vantrex.skysens.backend.query.domain.TimeBuckets#SLICE_SECONDS}) in the scope, without attributes.
     */
    List<SnapshotReading> newestPerSlice(EventScope scope);
}
