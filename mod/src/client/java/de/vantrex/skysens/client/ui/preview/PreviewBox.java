package de.vantrex.skysens.client.ui.preview;

import de.vantrex.skysens.client.ui.render.UiScale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/**
 * A preview box in GUI coordinates. Picture-in-picture render states take GUI coordinates and ignore the pose, while
 * the config screen draws under a pose scale of {@link UiScale#factor()}, so the box is scaled here.
 *
 * @param scissor the box itself, cut to the scissor area active when the box was made (GUI coordinates), so a preview
 *                never draws outside its box (e.g. over the controls above it)
 */
public record PreviewBox(int x0, int y0, int x1, int y1, ScreenRectangle scissor) {

    /** The virtual box {@code x, y, width, height} in GUI coordinates, clipped to itself and the scissor of {@code g}. */
    public static PreviewBox of(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        float f = UiScale.factor();
        int x0 = Math.round(x * f);
        int y0 = Math.round(y * f);
        int x1 = Math.round((x + width) * f);
        int y1 = Math.round((y + height) * f);
        ScreenRectangle clip = new ScreenRectangle(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
        ScreenRectangle outer = g.scissorStack.peek();
        if (outer != null) {
            ScreenRectangle both = clip.intersection(outer);
            // no overlap: an empty area, so nothing is drawn (null would mean "not clipped")
            clip = both != null ? both : new ScreenRectangle(x0, y0, 0, 0);
        }
        return new PreviewBox(x0, y0, x1, y1, clip);
    }

    public int width() {
        return x1 - x0;
    }

    public int height() {
        return y1 - y0;
    }

    /** Too small to render anything useful. */
    public boolean isEmpty() {
        return width() < 4 || height() < 4;
    }
}
