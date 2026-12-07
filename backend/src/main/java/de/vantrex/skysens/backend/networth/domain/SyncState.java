package de.vantrex.skysens.backend.networth.domain;

import java.time.Instant;

/**
 * The sync state of one player's item set on one profile ({@code networth_sync}).
 *
 * @param seq            seq of the last applied reading, or {@code null} before the first
 * @param outOfSyncSince when the set became incomplete, or {@code null} while it is complete
 * @param errorSeq       reading in which applying an event failed, or {@code null}: a full list with this seq does
 *                       not clear {@code outOfSyncSince}, it is incomplete itself
 * @param lastFullAt     time of the last applied full list, or {@code null}
 * @param lastReadingAt  time of the last applied reading, or {@code null}
 */
public record SyncState(Long seq, Instant outOfSyncSince, Long errorSeq, Instant lastFullAt, Instant lastReadingAt) {

    public static final SyncState NONE = new SyncState(null, null, null, null, null);

    public boolean outOfSync() {
        return outOfSyncSince != null;
    }

    /**
     * The state after applying a reading marker at {@code at}. A full list makes the set complete unless one of its own
     * events failed; any other reading whose {@code base} is not the last applied seq leaves a gap.
     */
    public SyncState after(ReadingMarker marker, Instant at) {
        if (marker.full()) {
            boolean failed = errorSeq != null && errorSeq == marker.seq();
            return new SyncState(marker.seq(), failed ? since(at) : null, failed ? errorSeq : null, at, at);
        }
        boolean gap = seq == null || marker.base() == null || marker.base() != seq.longValue();
        return new SyncState(marker.seq(), gap ? since(at) : outOfSyncSince, errorSeq, lastFullAt, at);
    }

    /**
     * The state after an event of reading {@code reading} failed to apply at {@code at}. {@code null} (unknown reading)
     * keeps the failed reading noted before.
     */
    public SyncState failed(Long reading, Instant at) {
        return new SyncState(seq, since(at), reading != null ? reading : errorSeq, lastFullAt, lastReadingAt);
    }

    private Instant since(Instant at) {
        return outOfSyncSince != null ? outOfSyncSince : at;
    }
}
