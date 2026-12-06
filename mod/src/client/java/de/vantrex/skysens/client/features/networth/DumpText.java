package de.vantrex.skysens.client.features.networth;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.Optional;

/** Turns a component into text with legacy formatting codes (section sign), so the dump keeps colors and bold. */
final class DumpText {

    /** The 16 vanilla colors, in the order of the codes 0-9a-f. */
    private static final int[] COLORS = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
    private static final String CODES = "0123456789abcdef";

    private static int indexOfColor(final int rgb) {
        for (int i = 0; i < COLORS.length; i++) {
            if (COLORS[i] == rgb) {
                return i;
            }
        }
        return -1;
    }

    private DumpText() {
    }

    static String raw(final Component component) {
        final StringBuilder out = new StringBuilder();
        component.visit((style, text) -> {
            if (!text.isEmpty()) {
                appendStyle(out, style);
                out.append(text);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return out.toString();
    }

    private static void appendStyle(final StringBuilder out, final Style style) {
        out.append("§r");
        final TextColor color = style.getColor();
        if (color != null) {
            final int index = indexOfColor(color.getValue());
            if (index >= 0) {
                out.append("§").append(CODES.charAt(index));
            } else {
                out.append("§#").append(String.format("%06x", color.getValue()));
            }
        }
        if (style.isBold()) {
            out.append("§l");
        }
        if (style.isItalic()) {
            out.append("§o");
        }
        if (style.isUnderlined()) {
            out.append("§n");
        }
        if (style.isStrikethrough()) {
            out.append("§m");
        }
        if (style.isObfuscated()) {
            out.append("§k");
        }
    }

}
