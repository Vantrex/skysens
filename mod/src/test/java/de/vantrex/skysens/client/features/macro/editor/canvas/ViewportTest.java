package de.vantrex.skysens.client.features.macro.editor.canvas;

import de.vantrex.skysens.client.features.macro.model.ViewportState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViewportTest {

    private static final int VIEW_W = 800;
    private static final int VIEW_H = 500;
    private static final int MARGIN = 24;

    private static Viewport viewport(double panX, double panY, double zoom) {
        final Viewport viewport = new Viewport();
        viewport.panX = panX;
        viewport.panY = panY;
        viewport.zoom = zoom;
        return viewport;
    }

    private static boolean shows(Viewport viewport, double x, double y, double w, double h) {
        return viewport.shows(x, y, w, h, VIEW_W, VIEW_H, MARGIN);
    }

    @Test
    void showsANodeInside() {
        assertTrue(shows(viewport(0, 0, 1.0), 100, 100, 150, 44));
    }

    @Test
    void doesNotShowACutOffOrDistantNode() {
        assertFalse(shows(viewport(0, 0, 1.0), 700, 100, 150, 44));
        assertFalse(shows(viewport(0, 0, 1.0), 100, -10, 150, 44));
        assertFalse(shows(viewport(0, 0, 1.0), 2000, 2000, 150, 44));
    }

    @Test
    void doesNotShowANodeSqueezedAgainstAnEdge() {
        assertFalse(shows(viewport(0, 0, 1.0), 100, 7, 150, 44));
        assertTrue(shows(viewport(0, 0, 1.0), 100, MARGIN, 150, 44));
    }

    @Test
    void appliesPanAndZoom() {
        // at 50% the node at (1200, 600) lands at (600, 300)
        assertTrue(shows(viewport(0, 0, 0.5), 1200, 600, 150, 44));
        assertFalse(shows(viewport(0, 0, 1.0), 1200, 600, 150, 44));
        assertTrue(shows(viewport(-1100, -500, 1.0), 1200, 600, 150, 44));
    }

    @Test
    void showsAnOversizedNodeThatCoversTheCanvas() {
        // twice as wide as the canvas: never completely visible
        assertTrue(shows(viewport(0, 0, 1.0), -400, 100, 1600, 100));
        assertTrue(shows(viewport(0, 0, 2.0), 100, -100, 100, 600));
    }

    @Test
    void doesNotShowAnOversizedNodeThatIsBarelyInView() {
        assertFalse(shows(viewport(0, 0, 1.0), 700, 100, 1600, 100));
        // wide enough, but cut off at the top on the other axis
        assertFalse(shows(viewport(0, 0, 1.0), -400, -50, 1600, 100));
    }

    @Test
    void centersAWorldPoint() {
        final Viewport viewport = viewport(0, 0, 0.5);
        viewport.centerOn(5000, -3000, VIEW_W, VIEW_H);
        assertTrue(shows(viewport, 4925, -3022, 150, 44));
    }

    @Test
    void refitsTheViewThatShowsOneNodeAtTheEdgeOnly() {
        // a saved view from the UI audit: one node is complete, but only 7 units below the top edge
        final List<Viewport.Box> nodes = List.of(new Viewport.Box(60, 60, 150, 44), new Viewport.Box(340, 20, 170, 56),
                new Viewport.Box(660, -70, 150, 44), new Viewport.Box(730, 90, 150, 44));
        final Viewport viewport = viewport(11.7, -38.4, 0.5);
        assertTrue(viewport.showsAny(nodes, 783, 479, 0));
        assertFalse(viewport.showsAny(nodes, 783, 479, MARGIN));

        viewport.fitToShow(nodes, 783, 479, 40, MARGIN);
        assertTrue(viewport.showsAny(nodes, 783, 479, MARGIN));
    }

    @Test
    void theFitAlwaysPassesTheCheck() {
        final List<List<Viewport.Box>> workflows = List.of(
                List.of(new Viewport.Box(0, 0, 150, 44)),
                // too far apart for the smallest zoom: the middle of the fitted bounds is empty
                List.of(new Viewport.Box(0, 0, 150, 44), new Viewport.Box(9000, 7000, 150, 44)),
                // a note too large for the canvas at any zoom
                List.of(new Viewport.Box(0, 0, 5000, 3000)));
        for (List<Viewport.Box> nodes : workflows) {
            for (int[] view : new int[][]{{VIEW_W, VIEW_H}, {354, 239}}) {
                final Viewport viewport = viewport(0, 0, 1.0);
                viewport.fitToShow(nodes, view[0], view[1], 40, MARGIN);
                assertTrue(viewport.showsAny(nodes, view[0], view[1], MARGIN), nodes + " in " + view[0] + "x" + view[1]);
            }
        }
    }

    /** The outer nodes of a four node workflow, 820 x 204 world units. */
    private static final List<Viewport.Box> WIDE = List.of(new Viewport.Box(60, 60, 150, 44),
            new Viewport.Box(340, 20, 170, 56), new Viewport.Box(660, -70, 150, 44), new Viewport.Box(730, 90, 150, 44));

    @Test
    void fitsAWideWorkflowIntoASmallCanvasBelowHalfZoom() {
        final Viewport viewport = viewport(0, 0, 1.0);
        viewport.fit(WIDE, 354, 215, 29);
        assertTrue(viewport.zoom < 0.5);
        for (Viewport.Box box : WIDE) {
            assertTrue(viewport.shows(box.x(), box.y(), box.w(), box.h(), 354, 215, MARGIN), box.toString());
        }
    }

    @Test
    void stepsOneZoomLevelAtATimeFromAFit() {
        final Viewport viewport = viewport(0, 0, 0.33);
        viewport.zoomStep(100, 100, 1);
        assertEquals(0.4, viewport.zoom);
        viewport.zoomStep(100, 100, 1);
        assertEquals(0.5, viewport.zoom);
        viewport.zoomStep(100, 100, 1);
        assertEquals(0.67, viewport.zoom);
        viewport.zoom = 0.33;
        viewport.zoomStep(100, 100, -1);
        assertEquals(0.25, viewport.zoom);
        viewport.zoom = 0.1;
        viewport.zoomStep(100, 100, -1);
        assertEquals(0.1, viewport.zoom);
    }

    @Test
    void keepsAZoomBelowHalfWhenSavedAndLoaded() {
        final ViewportState state = new ViewportState();
        viewport(12, -7, 0.25).store(state);
        final Viewport loaded = new Viewport();
        loaded.load(state);
        assertEquals(0.25, loaded.zoom);
    }

    @Test
    void shrinksTheHitReachOnlyBelowHalfZoom() {
        assertEquals(8.0, viewport(0, 0, 0.5).hitReach(8));
        assertEquals(16.0, viewport(0, 0, 2.0).hitReach(8));
        assertEquals(4.0, viewport(0, 0, 0.25).hitReach(8));
        assertEquals(3.0, viewport(0, 0, 0.1).hitReach(8));
    }

    @Test
    void keepsAZoomedInViewOfAnOversizedNode() {
        final List<Viewport.Box> note = List.of(new Viewport.Box(0, 0, 600, 400));
        assertTrue(viewport(-200, -150, 2.0).showsAny(note, VIEW_W, VIEW_H, MARGIN));
    }

}
