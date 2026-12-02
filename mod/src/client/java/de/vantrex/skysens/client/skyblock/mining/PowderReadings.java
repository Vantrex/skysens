package de.vantrex.skysens.client.skyblock.mining;

import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The powder balances shown by the game (T028). Not in the user's logs (tab and sidebar are never logged); the formats
 * are SkyHanni's ({@code HotmData}, {@code ScoreboardPattern}) and Skyblocker's ({@code PowderWidget}), which agree:
 * <ul>
 *     <li>Tab list "Powders:" widget: "Powders:", then " Mithril: 1,234", " Gemstone: 37,670", " Glacite: 5,000".</li>
 *     <li>Sidebar (fallback): "᠅ Mithril: 1,234" or "᠅ Gemstone Powder: 1,234".</li>
 * </ul>
 * Pure. Keys are {@code MITHRIL}, {@code GEMSTONE}, {@code GLACITE}.
 */
public final class PowderReadings {

    private static final String WIDGET = "Powders:";
    private static final Pattern WIDGET_LINE = Pattern.compile("^(Mithril|Gemstone|Glacite): ([\\d,]+)$");
    private static final Pattern SIDEBAR_LINE = Pattern.compile("^᠅ (Mithril|Gemstone|Glacite)(?: Powder)?:? ([\\d,]+)$");

    private PowderReadings() {
    }

    /** The balances of the tab list's Powders widget (trimmed lines), empty if it isn't shown. */
    public static @NotNull Map<String, Long> fromTab(@NotNull List<String> tabLines) {
        final Map<String, Long> powder = new LinkedHashMap<>();
        boolean inWidget = false;
        for (final String raw : tabLines) {
            final String line = raw.trim();
            if (line.equals(WIDGET)) {
                inWidget = true;
                continue;
            }
            if (!inWidget) {
                continue;
            }
            final Matcher matcher = WIDGET_LINE.matcher(line);
            if (!matcher.matches()) {
                break;
            }
            powder.put(matcher.group(1).toUpperCase(Locale.ROOT), Long.parseLong(matcher.group(2).replace(",", "")));
        }
        return powder;
    }

    /** The balances on the sidebar, empty if none is shown. */
    public static @NotNull Map<String, Long> fromSidebar(@NotNull List<String> sidebarLines) {
        final Map<String, Long> powder = new LinkedHashMap<>();
        for (final String raw : sidebarLines) {
            final Matcher matcher = SIDEBAR_LINE.matcher(raw.trim());
            if (matcher.matches()) {
                powder.put(matcher.group(1).toUpperCase(Locale.ROOT), Long.parseLong(matcher.group(2).replace(",", "")));
            }
        }
        return powder;
    }

}
