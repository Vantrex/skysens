package de.vantrex.skysens.client.features.networth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure helpers of the networth dump: item uuids become hashes, titles become file names. */
final class DumpSanitizer {

    private static final Pattern UUID_TEXT = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    /** A uuid as SNBT int array, e.g. {@code [I; 1, -2, 3, 4]} (skull owners). */
    private static final Pattern UUID_INTS = Pattern.compile("\\[I;\\s*-?\\d+\\s*,\\s*-?\\d+\\s*,\\s*-?\\d+\\s*,\\s*-?\\d+\\s*]");

    private DumpSanitizer() {
    }

    /** Replaces every uuid in the text by {@code uuid-<12 hex of sha256>}: equal uuids stay equal, the uuid is not recoverable by reading. */
    static String hashUuids(final String text) {
        final Matcher textMatcher = UUID_TEXT.matcher(text);
        final String first = textMatcher.replaceAll(m -> Matcher.quoteReplacement(hash(m.group().toLowerCase(Locale.ROOT))));
        return UUID_INTS.matcher(first).replaceAll(m -> Matcher.quoteReplacement(hash(m.group().replaceAll("\\s", ""))));
    }

    static String hash(final String value) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return "uuid-" + HexFormat.of().formatHex(digest, 0, 6);
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A file name part from a menu title: letters, digits and dashes only, at most 40 characters. */
    static String fileName(final String title) {
        final String clean = title.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-+|-+$", "");
        final String cut = clean.length() > 40 ? clean.substring(0, 40) : clean;
        return cut.isEmpty() ? "menu" : cut;
    }

}
