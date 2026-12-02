package de.vantrex.skysens.backend.query;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Which events a read query sees: whose ({@code owners}, resolved by {@link MemberResolver}), which profile, which
 * time range and which types. Every read query builds its {@code WHERE} clause from this, so access control lives in
 * one place.
 *
 * @param owners  players whose events are visible; never empty
 * @param profile profile filter
 * @param from    inclusive lower bound of {@code occurred_at}, or {@code null}
 * @param to      exclusive upper bound of {@code occurred_at}, or {@code null}
 * @param types   type filters ({@link TypeFilter}); empty = all types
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

    /**
     * Portable SQL condition for this scope on table alias {@code alias} (use {@code ""} for none) plus its named
     * parameters, prefixed with {@code s_} so callers can add their own.
     */
    public Sql where(String alias) {
        String p = alias.isEmpty() ? "" : alias + ".";
        StringBuilder sql = new StringBuilder(p).append("player_uuid IN (:s_owners)");
        Map<String, Object> params = new HashMap<>();
        params.put("s_owners", owners);
        switch (profile) {
            case ProfileFilter.Any any -> {
            }
            case ProfileFilter.Unknown unknown -> sql.append(" AND ").append(p).append("profile_id IS NULL");
            case ProfileFilter.Id id -> {
                sql.append(" AND ").append(p).append("profile_id = :s_profile");
                params.put("s_profile", id.profileId());
            }
        }
        if (from != null) {
            sql.append(" AND ").append(p).append("occurred_at >= :s_from");
            params.put("s_from", OffsetDateTime.ofInstant(from, ZoneOffset.UTC));
        }
        if (to != null) {
            sql.append(" AND ").append(p).append("occurred_at < :s_to");
            params.put("s_to", OffsetDateTime.ofInstant(to, ZoneOffset.UTC));
        }
        if (!types.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < types.size(); i++) {
                TypeFilter type = types.get(i);
                String name = "s_type" + i;
                if (type.prefix()) {
                    // '_' is a LIKE wildcard and occurs in type names, so it is escaped. '!' never occurs in a type.
                    parts.add(p + "type LIKE :" + name + " ESCAPE '!'");
                    params.put(name, type.value().replace("_", "!_") + "%");
                } else {
                    parts.add(p + "type = :" + name);
                    params.put(name, type.value());
                }
            }
            sql.append(" AND (").append(String.join(" OR ", parts)).append(")");
        }
        if (attribute != null) {
            // attributes are compact JSON text ({"slayerBoss":"REVENANT_5",...}); name and value are restricted to
            // characters JSON doesn't escape, so this matches exactly that pair. '_' and '%' are LIKE wildcards.
            sql.append(" AND ").append(p).append("attributes LIKE :s_attr ESCAPE '!'");
            params.put("s_attr", "%" + like("\"" + attribute.name() + "\":\"" + attribute.value() + "\"") + "%");
        }
        return new Sql(sql.toString(), params);
    }

    private static String like(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    /**
     * An exact attribute pair ({@link de.vantrex.skysens.shared.bi.api.QueryParams#ATTR}).
     *
     * @param name  the attribute key
     * @param value its value
     */
    public record Attribute(String name, String value) {
    }

    /** A SQL fragment and its named parameters. */
    public record Sql(String sql, Map<String, Object> params) {
    }

    /**
     * One entry of the {@code types} parameter.
     *
     * @param value  the type or type prefix
     * @param prefix whether it matches every type starting with {@code value}
     */
    public record TypeFilter(String value, boolean prefix) {

        public static TypeFilter exact(String type) {
            return new TypeFilter(type, false);
        }
    }
}
