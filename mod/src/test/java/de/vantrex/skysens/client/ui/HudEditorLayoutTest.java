package de.vantrex.skysens.client.ui;

import de.vantrex.skysens.client.ui.HudEditorLayout.Rect;
import de.vantrex.skysens.client.ui.HudEditorLayout.Snap;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HudEditorLayoutTest {

    private static Snap snap(float left, float top, Rect... others) {
        return HudEditorLayout.snap(new Rect(left, top, 50, 20), List.of(others), 400, 200, 4);
    }

    @Test
    void snapsToScreenEdgesAndCentre() {
        assertEquals(new Snap(0, 180, 0f, 200f), snap(3, 178));
        assertEquals(new Snap(350, 0, 400f, 0f), snap(347, 2));
        assertEquals(new Snap(175, 90, 200f, 100f), snap(172, 93));
    }

    @Test
    void leavesAFreePositionAlone() {
        assertEquals(new Snap(60, 40, null, null), snap(60, 40));
    }

    @Test
    void snapsBesideAndInLineWithOtherElements() {
        final Rect other = new Rect(100, 50, 40, 30);
        // left edge onto the other's right edge, top onto its top
        assertEquals(new Snap(140, 50, 140f, 50f), snap(142, 52, other));
        // right edge onto the other's left edge, bottom onto its bottom
        assertEquals(new Snap(50, 60, 100f, 80f), snap(48, 61, other));
    }

    @Test
    void takesTheNearestLine() {
        final Snap snap = snap(103, 40, new Rect(100, 150, 10, 10), new Rect(104, 120, 10, 10));
        assertEquals(104, snap.left());
    }

    @Test
    void keepsTheElementOnTheScreen() {
        assertEquals(new Snap(0, 180, 0f, 200f), snap(-30, 500));
        // lining up with this element would put the dragged one off screen
        assertNull(snap(345, 40, new Rect(352, 150, 10, 10)).guideY());
        assertEquals(350, snap(349, 40, new Rect(352, 150, 10, 10)).left());
    }

    @Test
    void hintStaysAtTheTopWhileThatIsFree() {
        final Rect hint = HudEditorLayout.placeHint(400, 200, 200, 20, List.of(new Rect(0, 0, 50, 50)), 4);
        assertEquals(new Rect(100, 4, 200, 20), hint);
    }

    @Test
    void hintMovesAwayFromAnElement() {
        final Rect element = new Rect(150, 0, 100, 40);
        final Rect hint = HudEditorLayout.placeHint(400, 200, 200, 20, List.of(element), 4);
        assertEquals(0, hint.overlap(element));
        assertEquals(176, hint.top());
    }

    @Test
    void hintCoversAsLittleAsPossibleWhenNothingIsFree() {
        final Rect hint = HudEditorLayout.placeHint(400, 200, 200, 20,
                List.of(new Rect(0, 0, 400, 180), new Rect(0, 180, 400, 20), new Rect(0, 0, 400, 30)), 4);
        assertEquals(true, hint.top() >= 30);
    }

}
