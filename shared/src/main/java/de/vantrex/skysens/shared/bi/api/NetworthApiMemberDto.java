package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * One member of the profile in {@link NetworthApiResponse}. Every member's categories include the profile's
 * {@code BANK_COOP} (as the tracker's per-member totals do), so a co-op total counts it once.
 *
 * @param member     member UUID
 * @param name       last known name, or {@code null}
 * @param self       whether this is the caller
 * @param categories per category, in display order
 * @param totals     sum over the OK categories
 */
public record NetworthApiMemberDto(String member, String name, boolean self, List<NetworthApiCategoryDto> categories,
        NetworthValues totals) {
}
