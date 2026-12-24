package de.vantrex.skysens.client.features.macro.editor.canvas;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViewportTest {

    private static final int VIEW_W = 800;
    private static final int VIEW_H = 500;
    private static final int MARGIN = 12;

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
    void aFitOfNodesShowsThem() {
        final Viewport viewport = viewport(0, 0, 1.0);
        viewport.fit(60, -70, 880, 134, VIEW_W, VIEW_H, 40);
        assertTrue(shows(viewport, 60, 60, 150, 44));
    }

}
