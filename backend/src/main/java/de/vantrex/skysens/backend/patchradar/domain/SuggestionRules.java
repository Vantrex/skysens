package de.vantrex.skysens.backend.patchradar.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Direction rules: what a patch note line says about the price of the items it names. Plain wording rules, no
 * language model; each rule names the items it covers (all of the line's items, or those after / before the phrase)
 * and a confidence. The first rule that covers an item in a line wins.
 *
 * <table>
 *     <tr><th>Wording</th><th>Items</th><th>Direction</th></tr>
 *     <tr><td>"no longer requires / asks for / uses X"</td><td>X; the item before (cheaper to make)</td><td>down</td></tr>
 *     <tr><td>source removed: "no longer drops", "removed ... from the loot"</td><td>all</td><td>up</td></tr>
 *     <tr><td>NPC price raised / lowered</td><td>all</td><td>up / down</td></tr>
 *     <tr><td>drop rate lowered / raised</td><td>all</td><td>up / down</td></tr>
 *     <tr><td>cost reduced / raised</td><td>all</td><td>down / up</td></tr>
 *     <tr><td>new source: "added X as a reward", "now drops", "added to the Bazaar", "can now be bought"</td><td>all</td><td>down</td></tr>
 *     <tr><td>new use: "recipe of Y to ... X", "now requires X", "can now be used"</td><td>X</td><td>up</td></tr>
 * </table>
 *
 * <p>Per note, an item with signals in both directions gets none (unclear); otherwise its signals combine
 * ({@code 1 - (1-a)(1-b)...}, at most {@link #MAX_CONFIDENCE}). Alpha notes count {@link #ALPHA_FACTOR} as much: they
 * can still change before the release.
 */
public final class SuggestionRules {

    static final double ALPHA_FACTOR = 0.8;
    static final double MAX_CONFIDENCE = 0.9;

    private enum Scope { ALL, AFTER, BEFORE }

    private record Rule(Pattern pattern, Scope scope, Direction direction, double confidence, String reason) {
    }

    private static final String DROP_WORDS = "(?:drops?|drop rates?|drop chances?|chances?|rates?|odds)";
    private static final String LOWER = "(?:reduced|lowered|decreased|halved|nerfed|cut)";
    private static final String RAISE = "(?:increased|raised|doubled|tripled|buffed|boosted)";

    private static final List<Rule> RULES = List.of(
            rule("no longer (?:requires?|asks? for|needs?|uses?|costs?|consumes?)", Scope.AFTER, Direction.DOWN, 0.7,
                    "no longer needed"),
            rule("no longer (?:requires?|asks? for|needs?|uses?|costs?|consumes?)", Scope.BEFORE, Direction.DOWN, 0.5,
                    "cheaper to make: an ingredient was removed"),
            rule("no longer (?:drops?|dropped|obtainable|available|sold)|removed .{0,60}\\b(?:from|as) (?:the |a )?"
                    + "(?:loot|drops?|rewards?|shop|bazaar)", Scope.ALL, Direction.UP, 0.6, "a source was removed"),
            rule("npc .{0,40}\\b" + RAISE + "|" + RAISE + " .{0,40}\\bnpc", Scope.ALL, Direction.UP, 0.5,
                    "NPC price raised (higher floor)"),
            rule("npc .{0,40}\\b" + LOWER + "|" + LOWER + " .{0,40}\\bnpc", Scope.ALL, Direction.DOWN, 0.5,
                    "NPC price lowered"),
            rule(LOWER + "\\b.{0,60}\\b" + DROP_WORDS + "\\b|\\b" + DROP_WORDS + "\\b.{0,40}\\b" + LOWER, Scope.ALL,
                    Direction.UP, 0.6, "drop rate lowered"),
            rule(RAISE + "\\b.{0,60}\\b" + DROP_WORDS + "\\b|\\b" + DROP_WORDS + "\\b.{0,40}\\b" + RAISE, Scope.ALL,
                    Direction.DOWN, 0.6, "drop rate raised"),
            rule(LOWER + "\\b.{0,30}\\b(?:cost|price|requirements?)\\b", Scope.ALL, Direction.DOWN, 0.6,
                    "cheaper to make"),
            rule(RAISE + "\\b.{0,30}\\b(?:cost|price|requirements?)\\b", Scope.ALL, Direction.UP, 0.5,
                    "more expensive to make"),
            rule("\\badded\\b.{0,60}\\bas (?:a |an )?(?:reward|drop|loot)|\\bnow drops?\\b|can now (?:drop|be "
                            + "(?:obtained|found|bought|purchased|crafted|dropped))|\\badded\\b.{0,60}\\bto the bazaar"
                            + "|\\bnow sold by\\b", Scope.ALL, Direction.DOWN, 0.5, "new source"),
            rule("(?:changed|reworked|updated) the recipe of .{0,80}?\\bto\\b", Scope.AFTER, Direction.UP, 0.5,
                    "new ingredient in a recipe"),
            rule("\\bnow (?:requires?|asks? for|needs?|uses?|costs?|consumes?)\\b", Scope.AFTER, Direction.UP, 0.6,
                    "now needed"),
            rule("can now be (?:used|applied|combined)|\\bnew uses?\\b", Scope.ALL, Direction.UP, 0.5, "new use"));

    private SuggestionRules() {
    }

    private static Rule rule(String regex, Scope scope, Direction direction, double confidence, String reason) {
        return new Rule(Pattern.compile(regex), scope, direction, confidence, reason);
    }

    /** The signals of one line ({@code index}: the line's position in the note), the first rule per item. */
    static List<MarketSignal> line(String text, int index, ItemMatcher matcher) {
        List<ItemMatcher.Found> found = matcher.find(text);
        if (found.isEmpty()) {
            return List.of();
        }
        List<String> words = ItemMatcher.textWords(text);
        String joined = String.join(" ", words).toLowerCase(Locale.ROOT);
        Map<String, MarketSignal> byItem = new LinkedHashMap<>();
        for (Rule rule : RULES) {
            Matcher m = rule.pattern().matcher(joined);
            if (!m.find()) {
                continue;
            }
            int startWord = wordAt(joined, m.start());
            int endWord = wordAt(joined, Math.max(m.start(), m.end() - 1));
            for (ItemMatcher.Found f : found) {
                boolean covered = switch (rule.scope()) {
                    case ALL -> true;
                    case AFTER -> f.word() > endWord;
                    case BEFORE -> f.word() < startWord;
                };
                if (covered && !byItem.containsKey(f.id())) {
                    byItem.put(f.id(), new MarketSignal(f.id(), rule.direction(), rule.confidence(), rule.reason(),
                            index));
                }
            }
        }
        return List.copyOf(byItem.values());
    }

    /** The index of the word that {@code offset} of {@code joined} (words joined by single spaces) lies in. */
    private static int wordAt(String joined, int offset) {
        int word = 0;
        for (int i = 0; i < offset && i < joined.length(); i++) {
            if (joined.charAt(i) == ' ') {
                word++;
            }
        }
        return word;
    }

    /**
     * One signal per item of {@code note}: combined over its lines, none for an item with signals both ways. The
     * signal keeps the reason and line of its strongest part.
     */
    public static List<MarketSignal> note(PatchNote note, ItemMatcher matcher) {
        Map<String, List<MarketSignal>> byItem = new LinkedHashMap<>();
        List<NoteLine> lines = note.lines();
        for (int i = 0; i < lines.size(); i++) {
            for (MarketSignal signal : line(lines.get(i).text(), i, matcher)) {
                byItem.computeIfAbsent(signal.itemId(), k -> new ArrayList<>()).add(signal);
            }
        }
        double factor = note.source() == PatchSource.ALPHA ? ALPHA_FACTOR : 1.0;
        List<MarketSignal> result = new ArrayList<>();
        for (List<MarketSignal> signals : byItem.values()) {
            Direction direction = signals.getFirst().direction();
            if (signals.stream().anyMatch(s -> s.direction() != direction)) {
                continue;
            }
            double keep = 1;
            MarketSignal strongest = signals.getFirst();
            for (MarketSignal s : signals) {
                keep *= 1 - s.confidence();
                if (s.confidence() > strongest.confidence()) {
                    strongest = s;
                }
            }
            double confidence = Math.min(MAX_CONFIDENCE, 1 - keep) * factor;
            result.add(new MarketSignal(strongest.itemId(), direction, Math.round(confidence * 100) / 100.0,
                    strongest.reason(), strongest.line()));
        }
        return result;
    }
}
