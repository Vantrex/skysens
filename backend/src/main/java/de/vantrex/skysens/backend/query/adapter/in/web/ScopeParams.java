package de.vantrex.skysens.backend.query.adapter.in.web;

import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.query.application.port.in.ScopeRequest;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.MemberSelector;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.time.Instant;

/** Parses the raw scope parameters of a read request; every malformed value is a 400. */
final class ScopeParams {

    private ScopeParams() {
    }

    static ScopeRequest parse(String profile, String from, String to, String types, String member, String attr) {
        EventScope.Attribute attribute = EventScope.Attribute.parse(attr);
        ProfileFilter profileFilter = ProfileFilter.parse(profile);
        Instant fromInstant = Params.instant(QueryParams.FROM, from);
        Instant toInstant = Params.instant(QueryParams.TO, to);
        Params.range(fromInstant, toInstant);
        MemberSelector memberSelector = MemberSelector.parse(member);
        // types is parsed by ResolveScopeUseCase after the access decision.
        return new ScopeRequest(profileFilter, fromInstant, toInstant, types, memberSelector, attribute);
    }

    /** {@code null} or empty = no key filter. */
    static String key(String key) {
        return key == null || key.isEmpty() ? null : key;
    }
}
