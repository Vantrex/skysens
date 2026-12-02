package de.vantrex.skysens.backend.query;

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
}
