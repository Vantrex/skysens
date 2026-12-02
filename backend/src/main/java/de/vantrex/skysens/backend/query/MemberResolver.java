package de.vantrex.skysens.backend.query;

import de.vantrex.skysens.backend.auth.AuthenticatedPlayer;
import de.vantrex.skysens.backend.coop.CoopShareRepository;
import de.vantrex.skysens.backend.web.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Turns the {@code member} parameter into the players whose events the caller may read. This is the only access
 * decision of the read endpoints: every query filters on {@code player_uuid IN (owners)}.
 *
 * <p>Other players' data is only visible within a co-op share grant (see {@code docs/architecture/bi.md#co-op-sharing}),
 * and grants are per profile, so it needs a specific {@code profile}; the query then only sees that profile's events:
 * <ul>
 *     <li>no member, or the caller's UUID: the caller</li>
 *     <li>{@code ALL} with a profile: the caller plus every owner who shares that profile with the caller (the co-op
 *     total); without a profile, or with {@code unknown}: the caller</li>
 *     <li>another UUID: that player, if they share the profile with the caller; else 403</li>
 * </ul>
 */
@Component
public class MemberResolver {

    private final CoopShareRepository shares;

    public MemberResolver(CoopShareRepository shares) {
        this.shares = shares;
    }

    /** The players visible for {@code member} on {@code profile}, never empty. */
    public List<UUID> resolve(AuthenticatedPlayer caller, ProfileFilter profile, String member) {
        if (member == null || member.isBlank()) {
            return List.of(caller.uuid());
        }
        if (QueryParams.MEMBER_ALL.equalsIgnoreCase(member)) {
            if (!(profile instanceof ProfileFilter.Id id)) {
                return List.of(caller.uuid());
            }
            List<UUID> owners = new ArrayList<>();
            owners.add(caller.uuid());
            for (CoopShareRepository.Member owner : shares.sharedWith(caller.uuid(), id.profileId())) {
                owners.add(owner.uuid());
            }
            return owners;
        }
        UUID uuid = QueryParser.uuid(QueryParams.MEMBER, member);
        if (uuid.equals(caller.uuid())) {
            return List.of(caller.uuid());
        }
        if (profile instanceof ProfileFilter.Id id
                && shares.sharedWith(caller.uuid(), id.profileId()).stream().anyMatch(m -> m.uuid().equals(uuid))) {
            return List.of(uuid);
        }
        throw new ApiException(HttpStatus.FORBIDDEN, ApiErrorCodes.FORBIDDEN,
                "That member does not share data of this profile with you");
    }
}
