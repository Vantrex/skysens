package de.vantrex.skysens.client.ui.model;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Settings search: every word of the query has to occur, in any order, in the option's name, description or path
 * (category and section names). The rank says where, lower is better.
 */
public final class SearchRank {

    public static final int NO_MATCH = -1;
    /** All words are in the name. */
    public static final int NAME = 0;
    /** At least one word is in the name. */
    public static final int PARTLY_NAME = 1;
    /** No word is in the name, at least one is in the description. */
    public static final int DESCRIPTION = 2;
    /** Only category and section names match. */
    public static final int PATH = 3;

    private SearchRank() {
    }

    /** The lower-cased words of a query. */
    public static List<String> words(String query) {
        String trimmed = query.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? List.of() : Arrays.asList(trimmed.split("\\s+"));
    }

    /** Rank of an option for the given {@link #words}, or {@link #NO_MATCH}. */
    public static int rank(List<String> words, String name, String description, String path) {
        String n = name.toLowerCase(Locale.ROOT);
        String d = description.toLowerCase(Locale.ROOT);
        String p = path.toLowerCase(Locale.ROOT);
        int inName = 0;
        boolean inDescription = false;
        for (String word : words) {
            if (n.contains(word)) {
                inName++;
            } else if (d.contains(word)) {
                inDescription = true;
            } else if (!p.contains(word)) {
                return NO_MATCH;
            }
        }
        if (inName == words.size()) {
            return NAME;
        }
        if (inName > 0) {
            return PARTLY_NAME;
        }
        return inDescription ? DESCRIPTION : PATH;
    }
}
