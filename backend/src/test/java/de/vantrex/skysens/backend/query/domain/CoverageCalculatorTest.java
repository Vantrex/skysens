package de.vantrex.skysens.backend.query.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.query.domain.CoverageCalculator.Interval;
import de.vantrex.skysens.backend.query.domain.CoverageCalculator.Marker;
import de.vantrex.skysens.backend.query.domain.CoverageCalculator.ProfileChange;
import de.vantrex.skysens.backend.query.domain.CoverageCalculator.Session;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CoverageCalculatorTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID P1 = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final UUID P2 = UUID.fromString("00000000-0000-0000-0000-0000000000f2");

    private static Marker start(long at) {
        return new Marker(at, true);
    }

    private static Marker end(long at) {
        return new Marker(at, false);
    }

    private static Session session(UUID member, long first, long last, Marker... markers) {
        return new Session(member, first, last, List.of(markers), List.of());
    }

    private static List<Interval> any(Session... sessions) {
        return CoverageCalculator.intervals(List.of(sessions), ProfileFilter.ANY, null, null);
    }

    @Test
    void startAndEndMakeOneInterval() {
        assertThat(any(session(A, 100, 500, start(100), end(500))))
                .containsExactly(new Interval(A, 100, 500));
    }

    @Test
    void sessionWithoutEndEndsAtItsLastEvent() {
        assertThat(any(session(A, 100, 900, start(100)))).containsExactly(new Interval(A, 100, 900));
    }

    @Test
    void biOffAndOnInOneSessionLeavesAGap() {
        assertThat(any(session(A, 100, 1000, start(100), end(300), start(600), end(1000))))
                .containsExactly(new Interval(A, 100, 300), new Interval(A, 600, 1000));
    }

    @Test
    void duplicateStartIsIgnored() {
        assertThat(any(session(A, 100, 1000, start(100), start(200), end(1000))))
                .containsExactly(new Interval(A, 100, 1000));
    }

    @Test
    void orphanEndCoversFromFirstEventOnlyAsFirstInterval() {
        // The start was lost (dropped queue segment): tracked from the session's first event.
        assertThat(any(session(A, 50, 500, end(500)))).containsExactly(new Interval(A, 50, 500));
        // An end after a closed interval adds nothing.
        assertThat(any(session(A, 50, 900, start(100), end(300), end(900)))).containsExactly(new Interval(A, 100, 300));
    }

    @Test
    void sessionWithoutMarkersIsNotTracked() {
        assertThat(any(session(A, 100, 900))).isEmpty();
    }

    @Test
    void clipsToRangeAndMergesOverlapsPerMember() {
        List<Interval> result = CoverageCalculator.intervals(List.of(
                        session(A, 100, 500, start(100), end(500)),
                        session(A, 400, 800, start(400), end(800)),
                        session(B, 0, 2000, start(0), end(2000))),
                ProfileFilter.ANY, 200L, 700L);
        assertThat(result).containsExactly(new Interval(A, 200, 700), new Interval(B, 200, 700));
        assertThat(CoverageCalculator.totalMs(result)).isEqualTo(1000);
        // Touching intervals merge too.
        assertThat(any(session(A, 0, 100, start(0), end(100)), session(A, 100, 200, start(100), end(200))))
                .containsExactly(new Interval(A, 0, 200));
    }

    @Test
    void emptyAndOutOfRangeIntervalsAreDropped() {
        assertThat(any(session(A, 100, 100, start(100), end(100)))).isEmpty();
        assertThat(CoverageCalculator.intervals(List.of(session(A, 100, 200, start(100), end(200))),
                ProfileFilter.ANY, 200L, 300L)).isEmpty();
    }

    private static Session withProfiles(long first, long last, List<Marker> markers, ProfileChange... changes) {
        return new Session(A, first, last, markers, new ArrayList<>(List.of(changes)));
    }

    @Test
    void profileSwitchSplitsTheSession() {
        // Start before the profile is known (null), P1 from 110, switch to P2 at 600.
        Session s = withProfiles(100, 1000, List.of(start(100), end(1000)),
                new ProfileChange(100, null), new ProfileChange(110, P1), new ProfileChange(600, P2));
        assertThat(CoverageCalculator.intervals(List.of(s), new ProfileFilter.Id(P1), null, null))
                .containsExactly(new Interval(A, 100, 600));
        assertThat(CoverageCalculator.intervals(List.of(s), new ProfileFilter.Id(P2), null, null))
                .containsExactly(new Interval(A, 600, 1000));
        assertThat(CoverageCalculator.intervals(List.of(s), ProfileFilter.UNKNOWN, null, null)).isEmpty();
    }

    @Test
    void eventsWithoutProfileAfterAKnownOneStayWithIt() {
        Session s = withProfiles(100, 1000, List.of(start(100), end(1000)),
                new ProfileChange(100, P1), new ProfileChange(400, null), new ProfileChange(500, P1));
        assertThat(CoverageCalculator.intervals(List.of(s), new ProfileFilter.Id(P1), null, null))
                .containsExactly(new Interval(A, 100, 1000));
    }

    @Test
    void sessionThatNeverKnowsItsProfileIsUnknown() {
        Session s = withProfiles(100, 1000, List.of(start(100), end(1000)), new ProfileChange(100, null));
        assertThat(CoverageCalculator.intervals(List.of(s), ProfileFilter.UNKNOWN, null, null))
                .containsExactly(new Interval(A, 100, 1000));
        assertThat(CoverageCalculator.intervals(List.of(s), new ProfileFilter.Id(P1), null, null)).isEmpty();
    }
}
