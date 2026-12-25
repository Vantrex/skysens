package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.features.bi.dashboard.DashboardLayout.Span;
import de.vantrex.skysens.client.features.bi.dashboard.DashboardLayout.Toolbar;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DashboardLayoutTest {

    /** Session, Today, 7 days, 30 days, All time, Custom... */
    private static final int[] LABELS = {36, 28, 30, 36, 38, 46};
    /** The same with an applied from - to range as the last label. */
    private static final int[] LONG = {36, 28, 30, 36, 38, 130};

    private static void assertFits(int width, Toolbar bar) {
        for (Span s : bar.segments()) {
            assertTrue(s.x() >= 0 && s.x() + s.w() <= width, "segment " + s);
            assertTrue(s.y() + DashboardLayout.LINE_H <= bar.height(), "segment " + s);
        }
        final Span p = bar.profile();
        if (p != null) {
            assertTrue(p.x() >= 0 && p.x() + p.w() <= width, "profile " + p);
        }
        final Span m = bar.member();
        if (m != null) {
            assertNotNull(p);
            assertTrue(m.x() >= 0 && m.x() + m.w() < p.x(), "member " + m);
        }
    }

    @Test
    void wideWindowKeepsEverythingOnOneLine() {
        final Toolbar bar = DashboardLayout.toolbar(643, LABELS, true, true, 0);
        assertEquals(DashboardLayout.LINE_H, bar.height());
        assertEquals(new Span(503, 0, 140), bar.profile());
        assertEquals(new Span(387, 0, 110), bar.member());
        assertEquals(new Span(2, 0, 50), bar.segments().getFirst());
        assertFits(643, bar);
    }

    @Test
    void smallWindowPutsTheSelectorsAboveTheRange() {
        // 1000x600 at the game's scale
        final Toolbar bar = DashboardLayout.toolbar(324, LABELS, true, true, 0);
        assertEquals(0, bar.profile().line());
        assertEquals(0, bar.member().line());
        assertEquals(140, bar.profile().w());
        assertEquals(110, bar.member().w());
        assertTrue(bar.segments().stream().allMatch(s -> s.line() == 1));
        assertFits(324, bar);
    }

    @Test
    void smallestScreenWrapsTheRangeAndShrinksTheSelectors() {
        final Toolbar bar = DashboardLayout.toolbar(161, LONG, true, true, 0);
        assertTrue(bar.bars().size() >= 2);
        assertEquals(78, bar.profile().w());
        assertEquals(77, bar.member().w());
        assertFits(161, bar);
    }

    @Test
    void aLabelWiderThanTheBarIsCutToIt() {
        final Toolbar bar = DashboardLayout.toolbar(120, LONG, true, false, 0);
        assertEquals(116, bar.segments().getLast().w());
        assertFits(120, bar);
    }

    @Test
    void sessionNoteMovesAboveTheRangeWhenThereIsNoRoom() {
        final Toolbar wide = DashboardLayout.toolbar(643, LABELS, false, false, 90);
        assertEquals(new Span(553, 0, 90), wide.note());
        assertNull(wide.profile());
        final Toolbar narrow = DashboardLayout.toolbar(324, LABELS, false, false, 90);
        assertEquals(0, narrow.note().line());
        assertTrue(narrow.segments().stream().allMatch(s -> s.line() == 1));
        assertFits(324, narrow);
    }

    @Test
    void revealScrollsOnlyAsFarAsNeeded() {
        // 10 rows of 20, 2 apart, in 165
        assertEquals(218, DashboardLayout.listHeight(10, 20, 2));
        assertEquals(0, DashboardLayout.reveal(0, 2, 10, 20, 2, 165, 10));
        assertEquals(53, DashboardLayout.reveal(0, 9, 10, 20, 2, 165, 10));
        assertEquals(0, DashboardLayout.reveal(53, 0, 10, 20, 2, 165, 10));
        assertEquals(23, DashboardLayout.reveal(0, 7, 10, 20, 2, 165, 14));
    }

    @Test
    void aListThatFitsNeverScrolls() {
        assertEquals(0, DashboardLayout.reveal(40, 9, 10, 20, 2, 357, 14));
    }
}
