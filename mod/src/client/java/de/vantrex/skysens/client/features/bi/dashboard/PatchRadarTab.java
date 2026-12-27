package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chips;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Heading;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Skeleton;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.client.skyblock.patchnotes.PatchNotesFeed;
import de.vantrex.skysens.client.skyblock.price.BazaarQuote;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.shared.bi.api.PatchNoteDto;
import de.vantrex.skysens.shared.bi.api.PatchNoteLineDto;
import de.vantrex.skysens.shared.bi.api.PatchSuggestionDto;
import de.vantrex.skysens.client.features.patchradar.PatchRadarFeature;
import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.util.Util;

/**
 * The Patch radar tab (T087, docs/architecture/patch-radar.md): the newest Hypixel Team notes of the SkyBlock alpha
 * and patch notes forums from our backend ({@link PatchNotesFeed}, also with BI off), and for the selected note the
 * items it names with their current prices: bazaar insta-buy / insta-sell, else the lowest BIN. Suggestions only.
 *
 * <p>The source filter and the selected note are remembered while the game runs (static, not saved).
 */
final class PatchRadarTab {

    /** Notes in the list. */
    static final int LIST_ROWS = 12;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM. HH:mm", Locale.ROOT);

    enum Filter {
        ALL("All"), ALPHA("Alpha"), LIVE("Patch notes");

        final String label;

        Filter(String label) {
            this.label = label;
        }

        boolean accepts(PatchNoteDto note) {
            return switch (this) {
                case ALL -> true;
                case ALPHA -> PatchNoteDto.ALPHA.equals(note.source());
                case LIVE -> PatchNoteDto.LIVE.equals(note.source());
            };
        }
    }

    // client thread only
    private static Filter filter = Filter.ALL;
    private static long selected = -1;
    private static int version;

    private PatchRadarTab() {
    }

    /** Changes whenever a choice in the tab changes, so the screen rebuilds its blocks. */
    static int version() {
        return version;
    }

    /** Asks the backend if the last answer allows it ({@link PatchNotesFeed#request(long)}). */
    static void poll(long now) {
        PatchNotesFeed.getInstance().request(now);
        ItemPriceService.getInstance().prefetchOwn();
    }

    /** The toolbar's status line. */
    static String statusLine(long now) {
        final PatchNotesFeed feed = PatchNotesFeed.getInstance();
        final PatchNotesFeed.Snapshot snapshot = feed.snapshot();
        if (snapshot == null) {
            return feed.problem() != null ? "Backend: " + feed.problem() : "Asking the backend...";
        }
        String line = snapshot.notes().size() + " notes, checked " + Format.duration(now - snapshot.checkedAt())
                + " ago";
        if (feed.problem() != null) {
            line += " - last request failed";
        }
        return line;
    }

    static List<Block> build(long now) {
        final PatchNotesFeed feed = PatchNotesFeed.getInstance();
        final PatchNotesFeed.Snapshot snapshot = feed.snapshot();
        final List<Block> out = new ArrayList<>();
        if (snapshot == null) {
            if (feed.problem() != null) {
                out.add(new Note("Patch notes not loaded", "The backend could not be asked: " + feed.problem()
                        + ". Press Refresh to try again.", NoteKind.WARNING));
            } else {
                out.add(new Skeleton("Recent notes", 6, false));
            }
            return out;
        }
        final List<Chip> filters = new ArrayList<>();
        for (Filter f : Filter.values()) {
            filters.add(new Chip(f.label, f == filter, () -> {
                filter = f;
                selected = -1;
                version++;
            }));
        }
        out.add(new Chips("Show", filters));

        final List<PatchNoteDto> notes = snapshot.notes().stream().filter(filter::accepts).toList();
        if (notes.isEmpty()) {
            out.add(new Note("No notes yet", "The backend has not found any notes of this kind yet. It checks the "
                    + "forum every few minutes.", NoteKind.INFO));
            return out;
        }
        PatchNoteDto note = notes.getFirst();
        for (PatchNoteDto n : notes) {
            if (n.id() == selected) {
                note = n;
            }
        }
        final int index = notes.indexOf(note);

        final List<Row> rows = new ArrayList<>();
        for (PatchNoteDto n : notes.subList(0, Math.min(LIST_ROWS, notes.size()))) {
            rows.add(new Row(List.of(n.title(), source(n), date(n.publishedAt()),
                    Integer.toString(itemIds(n).size())), n == note ? 1f : -1f));
        }
        out.add(new Table("Recent notes", List.of("Title", "Forum", "Posted", "Items"), rows, "No notes"));

        final List<Chip> navigation = new ArrayList<>();
        if (index > 0) {
            final long newer = notes.get(index - 1).id();
            navigation.add(new Chip("< Newer", false, () -> select(newer)));
        }
        if (index + 1 < notes.size()) {
            final long older = notes.get(index + 1).id();
            navigation.add(new Chip("Older >", false, () -> select(older)));
        }
        final String url = note.url();
        if (url != null && url.startsWith("https://hypixel.net/threads/")) {
            navigation.add(new Chip("Open thread", false, () -> openLink(url)));
        }
        out.add(new Chips("Note " + (index + 1) + " of " + notes.size(), navigation));

        out.add(new Heading(note.title()));
        final Map<String, List<String>> linesByItem = linesByItem(note);
        final int lineCount = note.lines() == null ? 0 : note.lines().size();
        out.add(new KpiRow(List.of(
                new Kpi("Forum", source(note), null),
                new Kpi("Posted", date(note.publishedAt()), Format.duration(now - note.publishedAt()) + " ago"),
                new Kpi("Lines", Integer.toString(lineCount), null),
                new Kpi("Items named", Integer.toString(linesByItem.size()), null))));

        final List<PatchSuggestionDto> ideas = note.suggestions() == null ? List.of() : note.suggestions();
        final List<Row> ideaRows = new ArrayList<>();
        for (PatchSuggestionDto idea : ideas) {
            final boolean up = "UP".equals(idea.direction());
            ideaRows.add(new Row(List.of(snapshot.itemNames().getOrDefault(idea.item(), idea.item()),
                    up ? "up" : "down", Math.round(idea.confidence() * 100) + "%",
                    PatchRadarFeature.action(idea.action()).replace(" at", ""), coins(idea.price()),
                    Format.compact(idea.weeklyCoins()) + "/week", idea.reason()), (float) idea.confidence()));
        }
        out.add(new Table("Order suggestions", List.of("Item", "Move", "Confidence", "Order", "At", "Traded",
                "Why"), ideaRows, "No suggestion: no line moves the price of a liquid bazaar item"));

        final List<Row> itemRows = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : linesByItem.entrySet()) {
            itemRows.add(itemRow(entry.getKey(), snapshot.itemNames()));
        }
        out.add(new Table("Items named, prices now", List.of("Item", "Insta-buy", "Insta-sell", "Lowest BIN"),
                itemRows, "This note names no item we know (new items get their id when Hypixel releases them)"));

        final List<Row> lineRows = new ArrayList<>();
        if (note.lines() != null) {
            for (PatchNoteLineDto line : note.lines()) {
                if (line.items() == null || line.items().isEmpty()) {
                    continue;
                }
                final List<String> names = new ArrayList<>();
                for (String id : line.items()) {
                    names.add(snapshot.itemNames().getOrDefault(id, id));
                }
                lineRows.add(new Row(List.of("  ".repeat(Math.min(3, line.depth())) + line.text(),
                        String.join(", ", names)), -1f));
            }
        }
        out.add(new Table("Lines naming items", List.of("Line", "Items"), lineRows, "No line names an item"));
        out.add(new Note("Suggestions only", "Suggestions come from simple rules on the note's wording and the "
                + "bazaar prices when the backend answered; the price table shows the prices now. Nothing is bought "
                + "or sold for you: you decide and place every order yourself. Alpha changes can still change or be "
                + "dropped before release.", NoteKind.INFO));
        return out;
    }

    private static void select(long id) {
        selected = id;
        version++;
    }

    private static Row itemRow(String id, Map<String, String> names) {
        final String name = names.getOrDefault(id, id);
        final ItemPriceService prices = ItemPriceService.getInstance();
        final Optional<BazaarQuote> quote = prices.getBazaarQuote(id);
        if (quote.isPresent()) {
            // insta-buy pays the lowest sell offer, insta-sell gets the highest buy order
            return new Row(List.of(name, coins(quote.get().sellOffer()), coins(quote.get().instaSell()), "-"), -1f);
        }
        final OptionalDouble bin = prices.getLowestBin(id);
        return new Row(List.of(name, "-", "-", bin.isPresent() ? coins(bin.getAsDouble()) : "no price"), -1f);
    }

    private static String coins(double value) {
        return value > 0 ? Format.compact(value) : "-";
    }

    /** Item id -> the texts of the lines naming it, in order of first appearance. */
    private static Map<String, List<String>> linesByItem(PatchNoteDto note) {
        final Map<String, List<String>> byItem = new LinkedHashMap<>();
        if (note.lines() != null) {
            for (PatchNoteLineDto line : note.lines()) {
                if (line.items() != null) {
                    for (String id : line.items()) {
                        byItem.computeIfAbsent(id, k -> new ArrayList<>()).add(line.text());
                    }
                }
            }
        }
        return byItem;
    }

    private static List<String> itemIds(PatchNoteDto note) {
        return new ArrayList<>(linesByItem(note).keySet());
    }

    private static String source(PatchNoteDto note) {
        return PatchNoteDto.ALPHA.equals(note.source()) ? "Alpha" : "Patch notes";
    }

    private static String date(long epochMillis) {
        return DATE.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()));
    }

    /** Minecraft's "open this link?" screen, back to the dashboard afterwards. */
    private static void openLink(String url) {
        final Minecraft minecraft = Minecraft.getInstance();
        final var parent = minecraft.gui.screen();
        try {
            final URI uri = URI.create(url);
            minecraft.gui.setScreen(new ConfirmLinkScreen(open -> {
                if (open) {
                    Util.getPlatform().openUri(uri);
                }
                minecraft.gui.setScreen(parent);
            }, url, true));
        } catch (IllegalArgumentException e) {
            // not a valid link: nothing to open
        }
    }
}
