package de.vantrex.skysens.backend.query.adapter.out.persistence;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.query.domain.EventScope;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The condition of an {@link EventScope}, as native SQL or as JPQL on {@link EventView}. This is the one place that
 * renders the scope, so the owner filter ({@code player_uuid IN (:s_owners)}), the only access control of the read
 * endpoints, can't drift between queries.
 *
 * @param sql    the condition
 * @param params its named parameters, prefixed with {@code s_} so callers can add their own
 */
record ScopeSql(String sql, Map<String, Object> params) {

    /** The condition in native SQL on the unaliased {@code event} table. */
    static ScopeSql sql(EventScope scope) {
        return of(scope, Function.identity(), at -> OffsetDateTime.ofInstant(at, ZoneOffset.UTC));
    }

    /** The condition in JPQL on the {@link EventView} alias {@code alias}. */
    static ScopeSql jpql(EventScope scope, String alias) {
        return of(scope, column -> alias + "." + EventView.field(column), at -> at);
    }

    private static ScopeSql of(EventScope scope, Function<String, String> col, Function<Instant, Object> time) {
        StringBuilder sql = new StringBuilder(col.apply("player_uuid")).append(" IN (:s_owners)");
        Map<String, Object> params = new HashMap<>();
        params.put("s_owners", scope.owners());
        switch (scope.profile()) {
            case ProfileFilter.Any any -> {
            }
            case ProfileFilter.Unknown unknown -> sql.append(" AND ").append(col.apply("profile_id")).append(" IS NULL");
            case ProfileFilter.Id id -> {
                sql.append(" AND ").append(col.apply("profile_id")).append(" = :s_profile");
                params.put("s_profile", id.profileId());
            }
        }
        if (scope.from() != null) {
            sql.append(" AND ").append(col.apply("occurred_at")).append(" >= :s_from");
            params.put("s_from", time.apply(scope.from()));
        }
        if (scope.to() != null) {
            sql.append(" AND ").append(col.apply("occurred_at")).append(" < :s_to");
            params.put("s_to", time.apply(scope.to()));
        }
        if (!scope.types().isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < scope.types().size(); i++) {
                EventScope.TypeFilter type = scope.types().get(i);
                String name = "s_type" + i;
                if (type.prefix()) {
                    // '_' is a LIKE wildcard and occurs in type names, so it is escaped. '!' never occurs in a type.
                    parts.add(col.apply("type") + " LIKE :" + name + " ESCAPE '!'");
                    params.put(name, type.value().replace("_", "!_") + "%");
                } else {
                    parts.add(col.apply("type") + " = :" + name);
                    params.put(name, type.value());
                }
            }
            sql.append(" AND (").append(String.join(" OR ", parts)).append(")");
        }
        if (scope.attribute() != null) {
            // attributes are compact JSON text ({"slayerBoss":"REVENANT_5",...}); name and value are restricted to
            // characters JSON doesn't escape, so this matches exactly that pair. '_' and '%' are LIKE wildcards.
            EventScope.Attribute attribute = scope.attribute();
            sql.append(" AND ").append(col.apply("attributes")).append(" LIKE :s_attr ESCAPE '!'");
            params.put("s_attr", "%" + like("\"" + attribute.name() + "\":\"" + attribute.value() + "\"") + "%");
        }
        return new ScopeSql(sql.toString(), params);
    }

    private static String like(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
