package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /coop/{profileId}}: the sharing state of one profile as the caller sees it.
 *
 * @param profileId    the profile
 * @param sharing      whether the caller shares this profile with at least one member
 * @param grantedTo    whom the caller shares with (empty when not sharing)
 * @param sharedWithMe the members who share their data of this profile with the caller; these are the members a
 *                     {@code member} query can name, and the co-op total ({@link QueryParams#MEMBER_ALL}) is the
 *                     caller plus them
 */
public record CoopStateDto(String profileId, Boolean sharing, List<CoopMemberDto> grantedTo,
                           List<CoopMemberDto> sharedWithMe) {
}
