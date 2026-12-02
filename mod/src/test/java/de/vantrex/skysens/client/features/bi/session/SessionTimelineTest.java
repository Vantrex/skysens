package de.vantrex.skysens.client.features.bi.session;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionTimelineTest {

    private static final long START = 1_000_000L;

    @Test
    void samplesEveryIntervalAndCountsActiveTime() {
        final SessionTimeline timeline = new SessionTimeline();
        for (long t = START; t <= START + 60_000; t += 50) {
            timeline.tick(t, START, (t - START) / 100.0, 500, true);
        }
        final List<SessionTimeline.Point> points = timeline.points(START + 60_000);
        // the start point plus one every 10 s
        assertEquals(7, points.size());
        assertEquals(0, points.getFirst().profit());
        assertEquals(60_000, timeline.activeMs());
        assertEquals(600, timeline.profit());
        assertEquals(600 / (60_000 / 3_600_000.0), timeline.profitPerHour(), 1e-6);
    }

    @Test
    void afkAndLongGapsAreNotActive() {
        final SessionTimeline timeline = new SessionTimeline();
        timeline.tick(START, START, 0, Double.NaN, true);
        timeline.tick(START + 50, START, 0, Double.NaN, true);
        timeline.tick(START + 100, START, 0, Double.NaN, false); // AFK
        timeline.tick(START + 5_100, START, 0, Double.NaN, true); // a 5 s gap (left SkyBlock, lag)
        timeline.tick(START + 5_150, START, 0, Double.NaN, true);
        assertEquals(100, timeline.activeMs());
        assertTrue(Double.isNaN(timeline.profitPerHour()));
    }

    @Test
    void keepsTheLastPurseReadingAndStartsOverOnANewSession() {
        final SessionTimeline timeline = new SessionTimeline();
        timeline.tick(START, START, 10, 1_000, true);
        timeline.tick(START + 50, START, 20, Double.NaN, true);
        assertEquals(1_000, timeline.purse());
        timeline.tick(START + 100, START + 100, 0, Double.NaN, true);
        assertTrue(Double.isNaN(timeline.purse()));
        assertEquals(0, timeline.activeMs());
        assertEquals(1, timeline.points(START + 100).size());
    }

    @Test
    void staysBoundedAndCoversTheWholeSession() {
        final SessionTimeline timeline = new SessionTimeline();
        final long end = START + 10 * 3_600_000L;
        for (long t = START; t <= end; t += 1_000) {
            timeline.tick(t, START, t - START, Double.NaN, true);
        }
        final List<SessionTimeline.Point> points = timeline.points(end);
        assertTrue(points.size() <= SessionTimeline.MAX_POINTS + 1, "size " + points.size());
        assertEquals(START, points.getFirst().at());
        assertEquals(end, points.getLast().at());
        assertTrue(timeline.interval() > SessionTimeline.SAMPLE_MS);
    }
}
