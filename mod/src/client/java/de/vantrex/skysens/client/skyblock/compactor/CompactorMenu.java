package de.vantrex.skysens.client.skyblock.compactor;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a Personal Compactor menu ({@code /compactor <skill>} or a right click on the compactor, SkyBlock 0.27.3+) from
 * its title and the items' names and lore. Pure (no Minecraft), unit tested with the user's captures (2026-12-04,
 * {@code /compactor combat}).
 *
 * <p>The menu: title {@code Personal Combat Compactor}, one item per compactable output, each with the lore
 * "Automatically compacts 160x Enchanted Magma Cream from your sacks into 1x Whipped Magma Cream." and its state
 * ("Click to enable!" + "DISABLED", or "Click to disable!" + "ENABLED"), a {@code Toggle Auto Compacting} button
 * ("Currently: ENABLED|MIXED|DISABLED") and a {@code Toggle 25% Threshold} button ("Currently: ENABLED|DISABLED").
 *
 * <p>Only what is shown is read; an item that is not in the slots (yet, or on another page) stays unknown.
 */
public final class CompactorMenu {

    /** "Personal Combat Compactor", "Personal Husbandry Compactor", with an optional page "(1/2)" before or after. */
    private static final Pattern TITLE = Pattern.compile(
            "^(?:\\(\\d+/\\d+\\)\\s*)?Personal (?:(.+?) )?Compactor(?:\\s*\\(\\d+/\\d+\\))?$");
    /** The item lore, wrapped lines joined with spaces. */
    private static final Pattern RECIPE = Pattern.compile(
            "Automatically compacts ([\\d,]+)x (.+?) from your sacks? into ([\\d,]+)x (.+?)\\.(?:\\s|$)");
    private static final Pattern CURRENTLY = Pattern.compile("^Currently: (ENABLED|DISABLED|MIXED)$");
    private static final Pattern THRESHOLD_BUTTON = Pattern.compile("^Toggle \\d+% Threshold$");
    private static final String AUTO_COMPACTING_BUTTON = "Toggle Auto Compacting";
    /** The key of a compactor whose title names no skill. */
    static final String UNNAMED = "Personal";

    /** What an item or button says about its state. */
    public enum State {
        ENABLED, DISABLED, MIXED, UNKNOWN
    }

    /** One slot of the menu: the hover name and the lore lines, formatting codes stripped. */
    public record Slot(@NotNull String name, @NotNull List<String> lore) {
    }

    /**
     * One compactable output.
     *
     * @param output the display name of the compacted item
     * @param input  the display name of what it is made of
     * @param amount how many inputs make one output
     * @param state  {@link State#ENABLED}, {@link State#DISABLED} or {@link State#UNKNOWN}
     */
    public record Item(@NotNull String output, @NotNull String input, int amount, @NotNull State state) {
    }

    /**
     * What the menu shows.
     *
     * @param compactor      the skill of the compactor ("Combat"), {@value #UNNAMED} if the title names none
     * @param items          the output items found in the slots
     * @param autoCompacting the "Toggle Auto Compacting" button, {@link State#UNKNOWN} if not found
     * @param threshold      the 25% threshold button, {@link State#UNKNOWN} if not found
     */
    public record Reading(@NotNull String compactor, @NotNull List<Item> items, @NotNull State autoCompacting,
                          @NotNull State threshold) {
    }

    private CompactorMenu() {
    }

    /** The compactor key of a menu title ("Combat"), null if the title is no compactor menu. */
    public static @Nullable String compactor(@NotNull String title) {
        final Matcher matcher = TITLE.matcher(title.trim());
        if (!matcher.matches()) {
            return null;
        }
        return matcher.group(1) == null ? UNNAMED : matcher.group(1).trim();
    }

    /** Reads the menu, null if the title is no compactor menu. */
    public static @Nullable Reading read(@NotNull String title, @NotNull List<Slot> slots) {
        final String compactor = compactor(title);
        if (compactor == null) {
            return null;
        }
        final List<Item> items = new ArrayList<>();
        State autoCompacting = State.UNKNOWN;
        State threshold = State.UNKNOWN;
        for (final Slot slot : slots) {
            final String name = slot.name().trim();
            if (name.equals(AUTO_COMPACTING_BUTTON)) {
                autoCompacting = currently(slot.lore());
                continue;
            }
            if (THRESHOLD_BUTTON.matcher(name).matches()) {
                threshold = currently(slot.lore());
                if (threshold == State.MIXED) {
                    threshold = State.UNKNOWN;
                }
                continue;
            }
            final Item item = item(slot.lore());
            if (item != null) {
                items.add(item);
            }
        }
        return new Reading(compactor, List.copyOf(items), autoCompacting, threshold);
    }

    /** One output item, null if the lore has no "Automatically compacts" sentence or no whole recipe. */
    static @Nullable Item item(@NotNull List<String> lore) {
        final Matcher matcher = RECIPE.matcher(String.join(" ", lore).replaceAll("\\s+", " ").trim());
        if (!matcher.find()) {
            return null;
        }
        final int inputs;
        final int outputs;
        try {
            inputs = Integer.parseInt(matcher.group(1).replace(",", ""));
            outputs = Integer.parseInt(matcher.group(3).replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
        if (outputs <= 0 || inputs % outputs != 0 || inputs / outputs < 2) {
            return null;
        }
        return new Item(matcher.group(4).trim(), matcher.group(2).trim(), inputs / outputs, itemState(lore));
    }

    /**
     * The state of an output item: the "ENABLED"/"DISABLED" line and the click hint ("Click to disable!" = enabled).
     * Either alone is enough; when they disagree it is unknown.
     */
    static @NotNull State itemState(@NotNull List<String> lore) {
        State line = State.UNKNOWN;
        State click = State.UNKNOWN;
        for (final String raw : lore) {
            final String text = raw.trim();
            switch (text.toUpperCase(Locale.ROOT)) {
                case "ENABLED" -> line = State.ENABLED;
                case "DISABLED" -> line = State.DISABLED;
                default -> {
                    if (text.equalsIgnoreCase("Click to disable!")) {
                        click = State.ENABLED;
                    } else if (text.equalsIgnoreCase("Click to enable!")) {
                        click = State.DISABLED;
                    }
                }
            }
        }
        if (line == State.UNKNOWN) {
            return click;
        }
        if (click == State.UNKNOWN || click == line) {
            return line;
        }
        return State.UNKNOWN;
    }

    /**
     * The state to save for an item: a lore that names no state keeps the one read before, null if there is none.
     */
    static @Nullable Boolean enabled(@NotNull State read, @Nullable Boolean before) {
        // no ternary: mixing Boolean and boolean would unbox a null "before"
        if (read == State.UNKNOWN) {
            return before;
        }
        return read == State.ENABLED;
    }

    /** The "Currently: X" line of a button. */
    private static State currently(List<String> lore) {
        for (final String line : lore) {
            final Matcher matcher = CURRENTLY.matcher(line.trim());
            if (matcher.matches()) {
                return State.valueOf(matcher.group(1));
            }
        }
        return State.UNKNOWN;
    }

}
