package de.vantrex.skysens.client.skyblock.player;

import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The essence balances in the tab list's Essence widget (T015). Pure, unit tested.
 * <p>
 * <b>Unverified in game.</b> From SkyHanni's public source (SkyHanniStudios/SkyHanni, branch beta):
 * {@code data/model/TabWidget.kt} {@code ESSENCE} header regex {@code "Essence:.*"}, and {@code data/CurrencyApi.kt}
 * pattern {@code essenceWidgetPattern} ({@code "\\s*(?<type>[\\w ]+): (?<amount>[\\d,]+)"}, test lines
 * {@code " Undead: 28,439"}, {@code " Crimson: 12"}; a shortened amount like "17k" is skipped). Keys are the type in
 * upper snake case: {@code WITHER}, {@code UNDEAD}, {@code CRIMSON}.
 */
public final class EssenceReadings {

    private static final Pattern HEADER = Pattern.compile("^Essence:.*$");
    private static final Pattern LINE = Pattern.compile("^([\\w ]+): ([\\d,]+)$");

    private EssenceReadings() {
    }

    /** The balances of the widget, empty if it isn't shown. */
    public static @NotNull Map<String, Long> fromTab(@NotNull List<String> tabLines) {
        final Map<String, Long> essence = new LinkedHashMap<>();
        boolean inWidget = false;
        for (final String raw : tabLines) {
            final String line = raw.trim();
            if (!inWidget) {
                inWidget = HEADER.matcher(line).matches();
                continue;
            }
            if (line.isEmpty()) {
                break;
            }
            final Matcher matcher = LINE.matcher(line);
            if (matcher.matches()) {
                essence.put(matcher.group(1).trim().toUpperCase(Locale.ROOT).replace(' ', '_'),
                        Long.parseLong(matcher.group(2).replace(",", "")));
            }
        }
        return essence;
    }
}
