package de.vantrex.skysens.backend.query;

import de.vantrex.skysens.backend.auth.AuthenticatedPlayer;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Builds the {@link EventScope} of a read request from its raw parameters. */
@Component
public class ScopeFactory {

    private final MemberResolver members;

    public ScopeFactory(MemberResolver members) {
        this.members = members;
    }

    public EventScope scope(AuthenticatedPlayer caller, String profile, String from, String to, String types,
            String member) {
        return scope(caller, profile, from, to, types, member, null);
    }

    /** As above, with the {@link QueryParams#ATTR} filter ({@code null}: none). */
    public EventScope scope(AuthenticatedPlayer caller, String profile, String from, String to, String types,
            String member, String attr) {
        EventScope.Attribute attribute = QueryParser.attribute(attr);
        ProfileFilter profileFilter = QueryParser.profile(profile);
        Instant fromInstant = QueryParser.instant(QueryParams.FROM, from);
        Instant toInstant = QueryParser.instant(QueryParams.TO, to);
        QueryParser.range(fromInstant, toInstant);
        return new EventScope(members.resolve(caller, profileFilter, member), profileFilter, fromInstant, toInstant,
                QueryParser.types(types), attribute);
    }
}
