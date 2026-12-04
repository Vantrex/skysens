package de.vantrex.skysens.backend.query.application.port.in;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.MemberSelector;
import java.time.Instant;
import java.util.List;

/**
 * The parsed scope parameters of a read request; the service turns it into an {@link EventScope} by resolving
 * {@code member} against the caller's co-op grants.
 *
 * @param profile   profile filter
 * @param from      inclusive lower bound, or {@code null}
 * @param to        exclusive upper bound, or {@code null}; after {@code from} when both are given
 * @param types     type filters, empty = all
 * @param member    whose events
 * @param attribute attribute filter, or {@code null}
 */
public record ScopeRequest(ProfileFilter profile, Instant from, Instant to, List<EventScope.TypeFilter> types,
        MemberSelector member, EventScope.Attribute attribute) {

    public ScopeRequest {
        types = List.copyOf(types);
    }
}
