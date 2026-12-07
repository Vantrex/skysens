package de.vantrex.skysens.backend.networth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SyncStateTest {

    private static final Instant T1 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-01T11:00:00Z");
    private static final Instant T3 = Instant.parse("2026-12-01T12:00:00Z");

    @Test
    void fullListThenContinuousReadingsStayInSync() {
        SyncState state = SyncState.NONE.after(new ReadingMarker(1, null, true), T1);
        assertThat(state).isEqualTo(new SyncState(1L, null, null, T1, T1));
        state = state.after(new ReadingMarker(2, 1L, false), T2);
        assertThat(state).isEqualTo(new SyncState(2L, null, null, T1, T2));
    }

    @Test
    void gapMarksOutOfSyncUntilTheNextFullList() {
        SyncState state = SyncState.NONE.after(new ReadingMarker(1, null, true), T1)
                .after(new ReadingMarker(3, 2L, false), T2);
        assertThat(state.outOfSync()).isTrue();
        assertThat(state.outOfSyncSince()).isEqualTo(T2);
        // stays since the first gap
        state = state.after(new ReadingMarker(4, 3L, false), T3);
        assertThat(state.outOfSyncSince()).isEqualTo(T2);
        state = state.after(new ReadingMarker(5, null, true), T3);
        assertThat(state.outOfSync()).isFalse();
        assertThat(state.seq()).isEqualTo(5L);
    }

    @Test
    void readingWithoutAnyBaseIsAGap() {
        assertThat(SyncState.NONE.after(new ReadingMarker(4, 3L, false), T1).outOfSync()).isTrue();
        // a non-full reading without base can't continue anything
        SyncState full = SyncState.NONE.after(new ReadingMarker(1, null, true), T1);
        assertThat(full.after(new ReadingMarker(2, null, false), T2).outOfSync()).isTrue();
    }

    @Test
    void failedEventInAFullListKeepsItOutOfSync() {
        SyncState state = SyncState.NONE.after(new ReadingMarker(1, null, true), T1).failed(2L, T2);
        assertThat(state.outOfSyncSince()).isEqualTo(T2);
        // the full list in which the event failed is incomplete itself
        state = state.after(new ReadingMarker(2, null, true), T2);
        assertThat(state.outOfSync()).isTrue();
        // the next full list repairs it
        state = state.after(new ReadingMarker(3, null, true), T3);
        assertThat(state.outOfSync()).isFalse();
        assertThat(state.errorSeq()).isNull();
    }

    @Test
    void failedEventOfAnUnknownReadingIsRepairedByTheNextFullList() {
        SyncState state = SyncState.NONE.failed(null, T1);
        assertThat(state.outOfSync()).isTrue();
        assertThat(state.after(new ReadingMarker(1, null, true), T2).outOfSync()).isFalse();
    }
}
