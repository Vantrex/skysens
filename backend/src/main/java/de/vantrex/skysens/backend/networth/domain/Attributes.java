package de.vantrex.skysens.backend.networth.domain;

import java.util.Map;

/** Reads typed values from event attributes (strings); malformed values are an {@link IllegalArgumentException}. */
final class Attributes {

    private Attributes() {
    }

    static long requireLong(Map<String, String> attributes, String name) {
        String value = attributes.get(name);
        if (value == null) {
            throw new IllegalArgumentException(name + " is missing");
        }
        try {
            long parsed = Long.parseLong(value.trim());
            if (parsed < 0) {
                throw new IllegalArgumentException(name + " must not be negative");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " is not a number");
        }
    }

    /** The long, or {@code null} if absent or malformed (display values). */
    static Long longOrNull(Map<String, String> attributes, String name) {
        String value = attributes == null ? null : attributes.get(name);
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static double doubleOr(Map<String, String> attributes, String name, double fallback) {
        String value = attributes.get(name);
        if (value == null) {
            return fallback;
        }
        try {
            return finite(Double.parseDouble(value.trim()), fallback);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " is not a number");
        }
    }

    static double finite(Double value, double fallback) {
        if (value == null) {
            return fallback;
        }
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("value is not finite");
        }
        return value;
    }

    static boolean flag(Map<String, String> attributes, String name) {
        return "true".equals(attributes.get(name));
    }
}
