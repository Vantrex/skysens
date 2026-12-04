package de.vantrex.skysens.backend.query.application.service;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.coop.application.port.in.CoopGrantQuery;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.query.application.port.in.ResolveScopeUseCase;
import de.vantrex.skysens.backend.query.application.port.in.ScopeRequest;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.MemberSelector;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
public class MemberResolver implements ResolveScopeUseCase {

    private final CoopGrantQuery grants;

    MemberResolver(CoopGrantQuery grants) {
        this.grants = grants;
    }

    /**
     * The scope of a request: its filters with the visible owners. The type filters are parsed after the access
     * decision, so a forbidden member is a 403 even when {@code types} is malformed too.
     */
    @Override
    public EventScope scope(AuthenticatedPlayer caller, ScopeRequest request) {
        List<UUID> owners = resolve(caller, request.profile(), request.member());
        return new EventScope(owners, request.profile(), request.from(), request.to(),
                EventScope.TypeFilter.parseList(request.types()), request.attribute());
    }

    /** The players visible for {@code member} on {@code profile}, never empty. */
    List<UUID> resolve(AuthenticatedPlayer caller, ProfileFilter profile, MemberSelector member) {
        return switch (member) {
            case MemberSelector.Caller c -> List.of(caller.uuid());
            case MemberSelector.All all -> {
                if (!(profile instanceof ProfileFilter.Id id)) {
                    yield List.of(caller.uuid());
                }
                List<UUID> owners = new ArrayList<>();
                owners.add(caller.uuid());
                owners.addAll(grants.ownersSharingWith(caller.uuid(), id.profileId()));
                yield owners;
            }
            case MemberSelector.Player player -> {
                UUID uuid = player.uuid();
                if (uuid.equals(caller.uuid())) {
                    yield List.of(caller.uuid());
                }
                if (profile instanceof ProfileFilter.Id id
                        && grants.ownersSharingWith(caller.uuid(), id.profileId()).contains(uuid)) {
                    yield List.of(uuid);
                }
                throw new ApiException(ApiException.Status.FORBIDDEN, ApiErrorCodes.FORBIDDEN,
                        "That member does not share data of this profile with you");
            }
        };
    }
}
