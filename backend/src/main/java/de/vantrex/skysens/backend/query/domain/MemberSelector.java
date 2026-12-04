package de.vantrex.skysens.backend.query.domain;

import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.util.UUID;

/** The {@code member} query parameter: whose events the caller asks for. */
public sealed interface MemberSelector {

    /** Absent: the caller. */
    record Caller() implements MemberSelector {
    }

    /** {@link QueryParams#MEMBER_ALL}: the co-op total. */
    record All() implements MemberSelector {
    }

    /** One player, the caller or another member. */
    record Player(UUID uuid) implements MemberSelector {
    }

    MemberSelector CALLER = new Caller();
    MemberSelector ALL = new All();

    /** {@code null}/blank = the caller, {@code ALL} (any case) = the co-op total, else a UUID. */
    static MemberSelector parse(String value) {
        if (value == null || value.isBlank()) {
            return CALLER;
        }
        if (QueryParams.MEMBER_ALL.equalsIgnoreCase(value)) {
            return ALL;
        }
        return new Player(Params.uuid(QueryParams.MEMBER, value));
    }
}
