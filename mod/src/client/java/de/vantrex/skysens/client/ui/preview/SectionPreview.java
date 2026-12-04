package de.vantrex.skysens.client.ui.preview;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A live preview shown next to an open section of the config screen (see
 * {@link de.vantrex.skysens.client.config.annotation.ConfigPreview}). One instance per screen and section, so view
 * state such as a rotation lives in the instance. A preview only reads the config; it never changes a value.
 * <p>
 * Coordinates are the config screen's virtual units (see {@link de.vantrex.skysens.client.ui.render.UiScale}); the
 * screen has already applied its pose scale. Use {@link PreviewBox} to turn a box into GUI coordinates for a
 * picture-in-picture render state.
 */
public interface SectionPreview {

    /** Height the preview wants for the given width, in virtual units. */
    int height(int width);

    /** Narrowest width the preview still works at; below it the panel is not shown. */
    default int minWidth() {
        return 100;
    }

    /** Short line under the panel title, or null for none (e.g. "Off: the game shows the default"). */
    default String note() {
        return null;
    }

    /** Draws the preview into the given box (virtual units). The mouse is off-screen when not over the panel. */
    void render(GuiGraphicsExtractor g, int x, int y, int width, int height, int mouseX, int mouseY);

    default boolean mouseClicked(double mx, double my, int button) {
        return false;
    }

    /** True while the preview owns a drag that started with a click on it. */
    default boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return false;
    }

    default void mouseReleased(double mx, double my, int button) {
    }

    /** Mouse wheel over the panel; true when the preview used it (the content then does not scroll). */
    default boolean mouseScrolled(double mx, double my, double scrollY) {
        return false;
    }
}
