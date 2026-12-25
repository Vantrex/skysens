package de.vantrex.skysens.client.ui.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ButtonColorsTest {

    @Test
    void labelsAreReadableInEveryThemeEvenOverABrightWorld() {
        for (ThemePreset preset : ThemePreset.values()) {
            for (boolean hover : new boolean[]{false, true}) {
                final ButtonColors colors = colors(preset, hover);
                // the fill is nearly opaque: what little shows through it is at worst white behind a dark theme
                final int behind = luminance(preset.palette().text()) > 0.5 ? 0xFFFFFFFF : 0xFF000000;
                final double ratio = contrast(colors.text(), over(colors.fill(), behind));
                assertTrue(ratio >= 4.5, preset + " hover=" + hover + ": " + ratio);
            }
        }
    }

    @Test
    void theButtonStandsOutFromCardsAndHoverShows() {
        for (ThemePreset preset : ThemePreset.values()) {
            final ThemePreset.Palette p = preset.palette();
            final int card = over(p.card(), over(p.panel(), 0xFF000000));
            final ButtonColors idle = colors(preset, false);
            final ButtonColors hover = colors(preset, true);
            assertTrue(contrast(over(idle.border(), card), card) >= 1.3, preset + " border");
            assertNotEquals(idle.fill(), hover.fill(), preset.name());
            assertTrue(contrast(over(hover.fill(), card), over(idle.fill(), card)) >= 1.1, preset + " hover");
        }
    }

    private static ButtonColors colors(ThemePreset preset, boolean hover) {
        return ButtonColors.of(preset.palette().popover(), preset.palette().text(), hover);
    }

    private static int over(int foreground, int background) {
        final double a = (foreground >>> 24) / 255.0;
        int out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            final int f = foreground >>> shift & 0xFF;
            final int b = background >>> shift & 0xFF;
            out |= (int) Math.round(f * a + b * (1 - a)) << shift;
        }
        return out;
    }

    private static double luminance(int argb) {
        final double[] weights = {0.0722, 0.7152, 0.2126};
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            final double v = (argb >>> i * 8 & 0xFF) / 255.0;
            sum += weights[i] * (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    private static double contrast(int a, int b) {
        final double x = luminance(a);
        final double y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }
}
