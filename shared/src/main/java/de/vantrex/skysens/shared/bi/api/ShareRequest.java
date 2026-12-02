package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Body of {@code PUT /coop/{profileId}/share}: the caller's complete share grant for that profile. Replaces the
 * previous grant; an empty list stops sharing (the caller's own data stays). See
 * {@code docs/architecture/bi.md#co-op-sharing}.
 *
 * @param members Minecraft names of the co-op members to share with, as read from the co-op tab list widget. The
 *                backend resolves them to account UUIDs (at most {@link #MAX_MEMBERS}; the caller's own name is
 *                ignored)
 */
public record ShareRequest(List<String> members) {

    /** More than a co-op can have (5 members, so 4 others); a longer list is refused. */
    public static final int MAX_MEMBERS = 10;
}
