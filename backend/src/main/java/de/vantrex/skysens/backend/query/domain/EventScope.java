package de.vantrex.skysens.backend.query.domain;

import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Which events a read query sees: whose ({@code owners}, resolved by the member resolver), which profile, which time
 * range and which types. Every read query filters by this, so access control lives in one place: the persistence
 * adapter renders it into one {@code WHERE} clause.
 *
 * @param owners    players whose events are visible; never empty
 * @param profile   profile filter
 * @param from      inclusive lower bound of {@code occurred_at}, or {@code null}
 * @param to        exclusive upper bound of {@code occurred_at}, or {@code null}
 * @param types     type filters ({@link TypeFilter}); empty = all types
 * @param attribute only events whose attributes hold this pair, or {@code null}
 */
public record EventScope(List<UUID> owners, ProfileFilter profile, Instant from, Instant to, List<TypeFilter> types,
        Attribute attribute) {

    public EventScope(List<UUID> owners, ProfileFilter profile, Instant from, Instant to, List<TypeFilter> types) {
        this(owners, profile, from, to, types, null);
    }

    public EventScope {
        if (owners.isEmpty()) {
            throw new IllegalArgumentException("owners must not be empty");
        }
        owners = List.copyOf(owners);
        types = List.copyOf(types);
    }

    /** The same scope with other types. */
    public EventScope withTypes(List<TypeFilter> newTypes) {
        return new EventScope(owners, profile, from, to, newTypes, attribute);
    }

    /** One required exact type (the {@code type} parameter). */
    public static String requireType(String value) {
        if (value == null || value.isBlank()) {
            throw ApiException.invalid(QueryParams.TYPE + " is required");
        }
        if (!EventValidator.isValidType(value)) {
            throw ApiException.invalid(QueryParams.TYPE + " is not a valid type");
        }
        return value;
    }

    /**
     * An exact attribute pair ({@link QueryParams#ATTR}). Name and value are restricted to characters JSON doesn't
     * escape, so a text match on the stored JSON finds exactly that pair.
     *
     * @param name  the attribute key
     * @param value its value
     */
    public record Attribute(String name, String value) {

        private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,63}");
        private static final Pattern VALUE = Pattern.compile("[A-Za-z0-9 _.:;,+-]{1,128}");

        /** {@code name:value}, or {@code null} if absent. */
        public static Attribute parse(String value) {
            if (value == null || value.isEmpty()) {
                return null;
            }
            int colon = value.indexOf(':');
            if (colon > 0) {
                String name = value.substring(0, colon);
                String attrValue = value.substring(colon + 1);
                if (NAME.matcher(name).matches() && VALUE.matcher(attrValue).matches()) {
                    return new Attribute(name, attrValue);
                }
            }
            throw ApiException.invalid(
                    QueryParams.ATTR + " must be <name>:<value> (letters, digits, space and _ . : ; , + -)");
        }
    }

    /**
     * One entry of the {@code types} parameter.
     *
     * @param value  the type or type prefix
     * @param prefix whether it matches every type starting with {@code value}
     */
    public record TypeFilter(String value, boolean prefix) {

        /** At most this many entries in {@code types}. */
        static final int MAX_ENTRIES = 32;

        public static TypeFilter exact(String type) {
            return new TypeFilter(type, false);
        }

        /** The {@code types} list: entries ending in '.' are prefixes, others exact types. */
        public static List<TypeFilter> parseList(String value) {
            List<TypeFilter> filters = new ArrayList<>();
            if (value == null || value.isBlank()) {
                return filters;
            }
            for (String entry : value.split(",")) {
                String type = entry.trim();
                if (type.isEmpty()) {
                    continue;
                }
                if (!EventValidator.isValidType(type)) {
                    throw ApiException.invalid("types contains an invalid type: " + type);
                }
                filters.add(new TypeFilter(type, type.endsWith(".")));
            }
            if (filters.size() > MAX_ENTRIES) {
                throw ApiException.invalid("types has more than " + MAX_ENTRIES + " entries");
            }
            return filters;
        }
    }
}
