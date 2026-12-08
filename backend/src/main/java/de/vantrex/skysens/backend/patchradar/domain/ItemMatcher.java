package de.vantrex.skysens.backend.patchradar.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Finds SkyBlock item names in a line of text and answers their ids, from the names of Hypixel's items resource.
 *
 * <p>Names and text are cut into words (letters, digits and the {@code ' + -} inside them; a trailing {@code 's} is
 * dropped). At each word the longest name starting there wins, then matching continues after it, so "Enchanted Copper
 * Block" is one match and not also "Copper". The last word may carry a plural {@code s} or {@code es} ("Enchanted
 * Copper Blocks"). Patch notes write item names capitalised, so a word the name capitalises must be capitalised in
 * the text too ("Mining Island" is an item, "mining islands" is not); otherwise case doesn't matter.
 *
 * <p>One-word names are common English words often ("Stone", "Glass", "Bread"), so they match only written exactly
 * as the item is named (capitalised) and not as the first word of the line, where every word is capitalised. A few
 * ids that only name a game concept are never matched ({@link #IGNORED_IDS}, {@code *_COLLECTION}). Several items
 * with the same name: the one whose id is the name itself ({@code GREATER_BACKPACK}) if there is one, else all of
 * them, at most {@link #MAX_IDS_PER_NAME}.
 */
public final class ItemMatcher {

    /** Ids named like a concept rather than an item ("Pet", "Rune"). */
    static final Set<String> IGNORED_IDS = Set.of("PET", "UNIQUE_RUNE");

    static final int MAX_IDS_PER_NAME = 5;

    /** Shortest one-word name that is matched. */
    static final int MIN_SINGLE_WORD_LENGTH = 4;

    private static final ItemMatcher EMPTY = new ItemMatcher(Map.of(), Map.of(), Map.of(), 0);

    private static final Pattern FORMATTING = Pattern.compile("§.");
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}'+\\-]+");

    /** Multi-word names: joined lower case words -> ids and which words must be capitalised. */
    private final Map<String, MultiName> multi;
    /** One-word names: lower case word -> the name's exact word -> ids. */
    private final Map<String, Map<String, List<String>>> single;
    private final Map<String, String> names;
    private final int maxWords;

    private ItemMatcher(Map<String, MultiName> multi, Map<String, Map<String, List<String>>> single,
            Map<String, String> names, int maxWords) {
        this.multi = multi;
        this.single = single;
        this.names = names;
        this.maxWords = maxWords;
    }

    /** A matcher that finds nothing (no item names known yet). */
    public static ItemMatcher empty() {
        return EMPTY;
    }

    /** A matcher for {@code namesById} (item id -> display name, formatting codes allowed). */
    public static ItemMatcher of(Map<String, String> namesById) {
        Map<String, Set<String>> multiIds = new HashMap<>();
        Map<String, boolean[]> multiCapitals = new HashMap<>();
        Map<String, Map<String, Set<String>>> singleIds = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        int maxWords = 0;
        for (Map.Entry<String, String> entry : namesById.entrySet()) {
            String id = entry.getKey();
            if (id == null || id.isBlank() || entry.getValue() == null || ignored(id)) {
                continue;
            }
            String name = FORMATTING.matcher(entry.getValue()).replaceAll("").strip();
            List<String> words = words(name);
            if (words.isEmpty()) {
                continue;
            }
            names.put(id, name);
            if (words.size() == 1) {
                String word = words.getFirst();
                if (word.length() < MIN_SINGLE_WORD_LENGTH) {
                    continue;
                }
                singleIds.computeIfAbsent(lower(word), k -> new HashMap<>())
                        .computeIfAbsent(word, k -> new TreeSet<>()).add(id);
            } else {
                String key = key(words);
                multiIds.computeIfAbsent(key, k -> new TreeSet<>()).add(id);
                boolean[] capitals = multiCapitals.computeIfAbsent(key, k -> {
                    boolean[] all = new boolean[words.size()];
                    Arrays.fill(all, true);
                    return all;
                });
                for (int w = 0; w < words.size(); w++) {
                    capitals[w] &= capitalised(words.get(w));
                }
            }
            maxWords = Math.max(maxWords, words.size());
        }
        Map<String, MultiName> multi = new HashMap<>();
        multiIds.forEach((key, ids) -> multi.put(key, new MultiName(pick(key, ids), multiCapitals.get(key))));
        Map<String, Map<String, List<String>>> single = new HashMap<>();
        singleIds.forEach((key, byExact) -> {
            Map<String, List<String>> picked = new HashMap<>();
            byExact.forEach((exact, ids) -> picked.put(exact, pick(key, ids)));
            single.put(key, picked);
        });
        return new ItemMatcher(multi, single, Map.copyOf(names), maxWords);
    }

    /** The display name of {@code id} (formatting codes removed), or {@code null} if unknown. */
    public String name(String id) {
        return names.get(id);
    }

    /** Whether the matcher knows no names. */
    public boolean isEmpty() {
        return names.isEmpty();
    }

    /** The ids of the items named in {@code text}, in order of appearance, each once. */
    public List<String> match(String text) {
        Set<String> found = new LinkedHashSet<>();
        for (Found f : find(text)) {
            found.add(f.id());
        }
        return List.copyOf(found);
    }

    /**
     * Every item mention in {@code text}: the id and the index of the mention's first word in {@link #words(String)}
     * of the text (several ids of one name share the index). In order of appearance; an id may appear more than once.
     */
    public List<Found> find(String text) {
        if (text == null || names.isEmpty()) {
            return List.of();
        }
        List<String> words = words(FORMATTING.matcher(text).replaceAll(""));
        List<Found> found = new ArrayList<>();
        int i = 0;
        while (i < words.size()) {
            int matched = 0;
            for (int length = Math.min(maxWords, words.size() - i); length >= 1 && matched == 0; length--) {
                List<String> ids = lookup(words, i, length);
                if (ids != null) {
                    for (String id : ids) {
                        found.add(new Found(id, i));
                    }
                    matched = length;
                }
            }
            i += Math.max(1, matched);
        }
        return found;
    }

    /** One item mention: the id and the index of its first word. */
    public record Found(String id, int word) {
    }

    private List<String> lookup(List<String> words, int start, int length) {
        if (length == 1) {
            if (start == 0) {
                return null;
            }
            String word = words.get(start);
            for (String candidate : singular(word)) {
                Map<String, List<String>> byExact = single.get(lower(candidate));
                if (byExact != null && byExact.containsKey(candidate)) {
                    return byExact.get(candidate);
                }
            }
            return null;
        }
        List<String> span = words.subList(start, start + length);
        String head = key(span.subList(0, length - 1));
        for (String last : singular(span.getLast())) {
            MultiName name = multi.get(head + " " + lower(last));
            if (name != null) {
                for (int w = 0; w < length; w++) {
                    if (name.capitals()[w] && !capitalised(span.get(w))) {
                        return null;
                    }
                }
                return name.ids();
            }
        }
        return null;
    }

    /** The word itself, then without a plural {@code s} / {@code es}. */
    private static List<String> singular(String word) {
        List<String> forms = new ArrayList<>(3);
        forms.add(word);
        String lower = lower(word);
        if (word.length() > 3 && lower.endsWith("s") && !lower.endsWith("ss")) {
            forms.add(word.substring(0, word.length() - 1));
            if (lower.endsWith("es")) {
                forms.add(word.substring(0, word.length() - 2));
            }
        }
        return forms;
    }

    private static List<String> pick(String key, Set<String> ids) {
        String canonical = key.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        if (ids.contains(canonical)) {
            return List.of(canonical);
        }
        return ids.stream().limit(MAX_IDS_PER_NAME).toList();
    }

    /** Whether {@code word} starts with an upper case letter. */
    private static boolean capitalised(String word) {
        return Character.isUpperCase(word.codePointAt(0));
    }

    /** A multi-word name: its ids and, per word, whether the text must capitalise it. */
    private record MultiName(List<String> ids, boolean[] capitals) {
    }

    private static boolean ignored(String id) {
        return IGNORED_IDS.contains(id) || id.endsWith("_COLLECTION");
    }

    /** The words {@link #find(String)} counts in: formatting codes removed, then {@link #words(String)}. */
    public static List<String> textWords(String text) {
        return words(FORMATTING.matcher(text).replaceAll(""));
    }

    /** The words of {@code text}: see the class comment. */
    public static List<String> words(String text) {
        String normalised = text.replace('’', '\'').replace('‘', '\'');
        List<String> words = new ArrayList<>();
        for (String raw : SEPARATORS.split(normalised)) {
            String word = strip(raw);
            if (word.length() > 2 && (word.endsWith("'s") || word.endsWith("'S"))) {
                word = strip(word.substring(0, word.length() - 2));
            }
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        return words;
    }

    private static String strip(String word) {
        int start = 0;
        int end = word.length();
        while (start < end && isJoiner(word.charAt(start))) {
            start++;
        }
        while (end > start && isJoiner(word.charAt(end - 1)) && word.charAt(end - 1) != '+') {
            end--;
        }
        return word.substring(start, end);
    }

    private static boolean isJoiner(char c) {
        return c == '\'' || c == '-' || c == '+';
    }

    private static String key(List<String> words) {
        StringBuilder key = new StringBuilder();
        for (String word : words) {
            if (!key.isEmpty()) {
                key.append(' ');
            }
            key.append(lower(word));
        }
        return key.toString();
    }

    private static String lower(String word) {
        return word.toLowerCase(Locale.ROOT);
    }
}
