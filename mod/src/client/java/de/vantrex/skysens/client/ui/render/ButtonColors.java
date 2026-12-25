package de.vantrex.skysens.client.ui.render;

/**
 * Colours of the neutral button: the accent stays reserved for the active state and a screen's main action. Fill and
 * border are mixed from the theme's opaque popover surface towards its text colour, so a button stands out from
 * cards, panels and popovers in dark and light themes, gets stronger while hovered, and its label stays readable
 * whatever is behind the window.
 */
public record ButtonColors(int fill, int border, int text) {

    private static final float FILL = 0.09f;
    private static final float FILL_HOVER = 0.18f;
    private static final float BORDER = 0.28f;
    private static final float BORDER_HOVER = 0.55f;

    /** The colours of an enabled button: {@code surface} is the theme's popover colour, {@code text} its text. */
    public static ButtonColors of(int surface, int text, boolean hover) {
        return new ButtonColors(mix(surface, text, hover ? FILL_HOVER : FILL),
                mix(surface, text, hover ? BORDER_HOVER : BORDER), text);
    }

    /** A button that can't be used: barely raised, with the faint text colour. */
    public static ButtonColors disabled(int surface, int text, int textFaint) {
        return new ButtonColors(mix(surface, text, FILL / 2), mix(surface, text, BORDER / 2), textFaint);
    }

    private static int mix(int from, int to, float t) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            final int a = from >>> shift & 0xFF;
            final int b = to >>> shift & 0xFF;
            out |= Math.round(a + (b - a) * t) << shift;
        }
        return out;
    }
}
