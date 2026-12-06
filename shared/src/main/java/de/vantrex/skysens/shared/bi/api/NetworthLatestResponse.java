package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /networth/latest}. With {@code member=ALL}, categories and totals are summed over the resolved
 * owners except {@code BANK_COOP}, which counts once (the newest reading).
 *
 * @param profile        profile UUID
 * @param member         the member asked for ({@code ALL} for the co-op total)
 * @param categories     per category
 * @param containers     per container with its last seen time
 * @param totals         sum over all categories
 * @param syncState      whether the item list is complete
 * @param outOfSyncSince epoch millis, only when {@code OUT_OF_SYNC}, else {@code null}
 * @param members        per-member totals, only with {@code member=ALL}, else {@code null}
 * @param sharingMembers how many members are included (with {@code ALL}), else {@code null}
 * @param memberCount    how many members the co-op has (with {@code ALL}), else {@code null}
 */
public record NetworthLatestResponse(String profile, String member, List<NetworthCategoryDto> categories,
        List<NetworthContainerDto> containers, NetworthValues totals, NetworthSyncState syncState, Long outOfSyncSince,
        List<NetworthMemberDto> members, Integer sharingMembers, Integer memberCount) {
}
