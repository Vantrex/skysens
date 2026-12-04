package de.vantrex.skysens.backend.event.domain;

import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.util.UUID;

/** The {@code profile} query parameter: any profile, events without a profile, or one profile. */
public sealed interface ProfileFilter {

    /** No filter: every profile and the events without one. */
    record Any() implements ProfileFilter {
    }

    /** Only events with {@code profile_id IS NULL} (legacy import, profile not known when recorded). */
    record Unknown() implements ProfileFilter {
    }

    /** Only events of this profile. */
    record Id(UUID profileId) implements ProfileFilter {
    }

    ProfileFilter ANY = new Any();
    ProfileFilter UNKNOWN = new Unknown();

    /** {@code null}/blank = any profile, {@link QueryParams#PROFILE_UNKNOWN} = events without profile, else a UUID. */
    static ProfileFilter parse(String value) {
        if (value == null || value.isBlank()) {
            return ANY;
        }
        if (QueryParams.PROFILE_UNKNOWN.equalsIgnoreCase(value)) {
            return UNKNOWN;
        }
        return new Id(Params.uuid(QueryParams.PROFILE, value));
    }
}
