package de.vantrex.skysens.client.bi.networth;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the SNBT text the snapshot store keeps per item ({@code CompoundTag.toString()}) into the plain tree the
 * valuation engine takes ({@code NwItem.extra}): compounds become {@link LinkedHashMap} in NBT order, lists and typed
 * arrays {@link List}, byte/short/int/long numbers {@link Long}, float/double numbers {@link Double}, strings
 * {@link String}. Pure Java (no Minecraft types), so it is unit tested; lenient about whitespace and quoting.
 */
public final class Snbt {

    private final String text;
    private int pos;

    private Snbt(String text) {
        this.text = text;
    }

    /**
     * Parses a compound.
     *
     * @throws IllegalArgumentException if the text is not a well-formed SNBT compound
     */
    public static @NotNull Map<String, Object> parseCompound(@NotNull String text) {
        final Snbt snbt = new Snbt(text);
        snbt.skipWhitespace();
        final Map<String, Object> compound = snbt.readCompound();
        snbt.skipWhitespace();
        if (snbt.pos != text.length()) {
            throw snbt.error("trailing characters");
        }
        return compound;
    }

    private Object readValue() {
        skipWhitespace();
        if (pos >= text.length()) {
            throw error("value expected");
        }
        final char c = text.charAt(pos);
        if (c == '{') {
            return readCompound();
        }
        if (c == '[') {
            return readList();
        }
        if (c == '"' || c == '\'') {
            return readQuoted();
        }
        return literal(readUnquoted());
    }

    private Map<String, Object> readCompound() {
        expect('{');
        final Map<String, Object> map = new LinkedHashMap<>();
        skipWhitespace();
        if (peek() == '}') {
            pos++;
            return map;
        }
        while (true) {
            skipWhitespace();
            final String key = peek() == '"' || peek() == '\'' ? readQuoted() : readUnquoted();
            if (key.isEmpty()) {
                throw error("key expected");
            }
            skipWhitespace();
            expect(':');
            map.put(key, readValue());
            skipWhitespace();
            if (peek() == ',') {
                pos++;
                continue;
            }
            expect('}');
            return map;
        }
    }

    private List<Object> readList() {
        expect('[');
        skipWhitespace();
        // typed arrays: [B;1b,2b], [I;1,2], [L;1L,2L]
        if (pos + 1 < text.length() && text.charAt(pos + 1) == ';' && "BIL".indexOf(text.charAt(pos)) >= 0) {
            pos += 2;
        }
        final List<Object> list = new ArrayList<>();
        skipWhitespace();
        if (peek() == ']') {
            pos++;
            return list;
        }
        while (true) {
            list.add(readValue());
            skipWhitespace();
            if (peek() == ',') {
                pos++;
                continue;
            }
            expect(']');
            return list;
        }
    }

    private String readQuoted() {
        final char quote = text.charAt(pos++);
        final StringBuilder out = new StringBuilder();
        while (pos < text.length()) {
            final char c = text.charAt(pos++);
            if (c == quote) {
                return out.toString();
            }
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (pos >= text.length()) {
                break;
            }
            final char escaped = text.charAt(pos++);
            switch (escaped) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'r' -> out.append('\r');
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 's' -> out.append(' ');
                case 'x' -> out.append((char) hex(2));
                case 'u' -> out.append((char) hex(4));
                case 'U' -> out.appendCodePoint(hex(8));
                default -> out.append(escaped); // \\ \" \'
            }
        }
        throw error("unterminated string");
    }

    private int hex(int digits) {
        if (pos + digits > text.length()) {
            throw error("bad escape");
        }
        try {
            final int value = Integer.parseUnsignedInt(text.substring(pos, pos + digits), 16);
            pos += digits;
            return value;
        } catch (NumberFormatException e) {
            throw error("bad escape");
        }
    }

    private String readUnquoted() {
        final int start = pos;
        while (pos < text.length() && isUnquoted(text.charAt(pos))) {
            pos++;
        }
        return text.substring(start, pos);
    }

    private static boolean isUnquoted(char c) {
        return c >= '0' && c <= '9' || c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z'
                || c == '_' || c == '-' || c == '.' || c == '+';
    }

    /** An unquoted token: a number with an optional type suffix, true/false, or else a bare string. */
    private Object literal(String token) {
        if (token.isEmpty()) {
            throw error("value expected");
        }
        if (token.equals("true")) {
            return 1L;
        }
        if (token.equals("false")) {
            return 0L;
        }
        final char last = Character.toLowerCase(token.charAt(token.length() - 1));
        final String digits = "bslfd".indexOf(last) >= 0 && token.length() > 1 ? token.substring(0, token.length() - 1)
                : token;
        try {
            if (last == 'f' || last == 'd' || digits.indexOf('.') >= 0 || digits.indexOf('e') >= 0
                    || digits.indexOf('E') >= 0) {
                if (looksNumeric(digits)) {
                    return Double.parseDouble(digits);
                }
            } else if (looksNumeric(digits)) {
                return Long.parseLong(digits.replace("_", ""));
            }
        } catch (NumberFormatException ignored) {
            // falls through to a string
        }
        return token;
    }

    private static boolean looksNumeric(String s) {
        if (s.isEmpty()) {
            return false;
        }
        final char first = s.charAt(0);
        return first >= '0' && first <= '9' || (first == '-' || first == '+' || first == '.') && s.length() > 1;
    }

    private char peek() {
        return pos < text.length() ? text.charAt(pos) : '\0';
    }

    private void expect(char c) {
        if (peek() != c) {
            throw error("'" + c + "' expected");
        }
        pos++;
    }

    private void skipWhitespace() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private IllegalArgumentException error(String message) {
        return new IllegalArgumentException("SNBT: " + message + " at " + pos);
    }
}
