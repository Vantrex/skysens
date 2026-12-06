package de.vantrex.skysens.shared.networth.util;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * JavaScript value semantics used by the ported SkyHelper-Networth rules, so the port behaves like the original on
 * odd data (missing attributes, numbers stored as strings, ...). Values are the plain tree of {@link de.vantrex.skysens
 * .shared.networth.model.NwItem#extra()}: {@code String}, {@code Number}, {@code Boolean}, {@code List}, {@code Map}.
 */
public final class Js {

    private static final Pattern FORMATTING = Pattern.compile("§[0-9a-fk-or]", Pattern.CASE_INSENSITIVE);
    private static final Pattern PERCENT_TAGS = Pattern.compile("%%[^%]+%%");
    private static final Pattern NON_DIGITS = Pattern.compile("\\D");

    /** JS {@code Number(value)}: {@code NaN} for missing or non-numeric values. */
    public static double num(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof Boolean bool) {
            return bool ? 1 : 0;
        }
        if (value instanceof String string) {
            String trimmed = string.trim();
            if (trimmed.isEmpty()) {
                return 0;
            }
            try {
                return Double.parseDouble(trimmed);
            } catch (NumberFormatException e) {
                return Double.NaN;
            }
        }
        return Double.NaN;
    }

    /** JS {@code value ?? 0} followed by a numeric use: missing values count as 0. */
    public static double numOrZero(Object value) {
        if (value == null) {
            return 0;
        }
        double number = num(value);
        return Double.isNaN(number) ? 0 : number;
    }

    /** JS truthiness. */
    public static boolean truthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            double d = number.doubleValue();
            return d != 0 && !Double.isNaN(d);
        }
        if (value instanceof String string) {
            return !string.isEmpty();
        }
        return true;
    }

    /** JS truthiness of a number: not 0 and not NaN. */
    public static boolean truthy(double value) {
        return value != 0 && !Double.isNaN(value);
    }

    /** JS template string conversion ({@code `${value}`}): integral numbers without a fraction, null as "undefined". */
    public static String str(Object value) {
        if (value == null) {
            return "undefined";
        }
        if (value instanceof Number number) {
            return str(number.doubleValue());
        }
        return value.toString();
    }

    /** JS number to string: integral numbers without ".0". */
    public static String str(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value) && Math.abs(value) < 1e21) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    /** {@code parseInt(value.toString().replace(/\D/g, ''))}: {@code NaN} when no digit is left. */
    public static double parseIntDigits(Object value) {
        String digits = NON_DIGITS.matcher(str(value)).replaceAll("");
        if (digits.isEmpty()) {
            return Double.NaN;
        }
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return Double.parseDouble(digits);
        }
    }

    /** The value as a map, or {@code null} if it is not one. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    /** The value as a list, or {@code null} if it is not one. */
    @SuppressWarnings("unchecked")
    public static List<Object> list(Object value) {
        return value instanceof List<?> list ? (List<Object>) list : null;
    }

    /** {@code Object.keys(value ?? {}).length > 0} for maps, {@code value?.length > 0} for lists. */
    public static boolean nonEmpty(Object value) {
        if (value instanceof Map<?, ?> map) {
            return !map.isEmpty();
        }
        if (value instanceof List<?> list) {
            return !list.isEmpty();
        }
        if (value instanceof String string) {
            return !string.isEmpty();
        }
        return false;
    }

    /** {@code list.includes(value)} for the immutable constant collections, which reject {@code null}. */
    public static boolean in(Collection<?> collection, Object value) {
        return value != null && collection.contains(value);
    }

    /** {@code map[key]} for the immutable constant maps, which reject a {@code null} key. */
    public static <V> V get(Map<String, V> map, String key) {
        return key == null ? null : map.get(key);
    }

    /** Upper case without locale surprises. */
    public static String upper(String value) {
        return value.toUpperCase(Locale.ROOT);
    }

    /** SkyHelper's {@code titleCase}: lower case, underscores to spaces, each word capitalised. */
    public static String titleCase(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String[] words = value.toLowerCase(Locale.ROOT).replace('_', ' ').split(" ", -1);
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                out.append(' ');
            }
            String word = words[i];
            if (!word.isEmpty()) {
                out.append(Character.toUpperCase(word.charAt(0))).append(word, 1, word.length());
            }
        }
        return out.toString();
    }

    /** Removes Minecraft formatting codes ({@code §a}) and Hypixel's {@code %%...%%} placeholders. */
    public static String stripFormatting(String value) {
        if (value == null) {
            return null;
        }
        return PERCENT_TAGS.matcher(FORMATTING.matcher(value).replaceAll("")).replaceAll("");
    }

    private Js() {
    }
}
