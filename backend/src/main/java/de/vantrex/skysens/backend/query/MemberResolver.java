package de.vantrex.skysens.backend.query;

import de.vantrex.skysens.backend.auth.AuthenticatedPlayer;
import de.vantrex.skysens.backend.web.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Turns the {@code member} parameter into the players whose events the caller may read. This is the only access
 * decision of the read endpoints: every query filters on {@code player_uuid IN (owners)}.
 *
 * <p>Until co-op sharing (T011) only the caller's own data is visible: no member or the caller's UUID and
 * {@code ALL} give the caller, any other UUID is 403. T011 adds the players who granted the caller access to the
 * profile here (a specific profile is then required for other members' data); the endpoints stay as they are.
 */
@Component
public class MemberResolver {

    /** The players visible for {@code member} on {@code profile}, never empty. */
    public List<UUID> resolve(AuthenticatedPlayer caller, ProfileFilter profile, String member) {
        if (member == null || member.isBlank() || QueryParams.MEMBER_ALL.equalsIgnoreCase(member)) {
            return List.of(caller.uuid());
        }
        UUID uuid = QueryParser.uuid(QueryParams.MEMBER, member);
        if (uuid.equals(caller.uuid())) {
            return List.of(caller.uuid());
        }
        throw new ApiException(HttpStatus.FORBIDDEN, ApiErrorCodes.FORBIDDEN, "That member does not share data with you");
    }
}
