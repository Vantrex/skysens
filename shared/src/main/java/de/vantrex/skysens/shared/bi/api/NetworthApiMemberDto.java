package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * One member of the profile in {@link NetworthApiResponse}. Every current member is listed (Hypixel's API shows them
 * to anyone); the comparison with the tracker is only for {@code shared} members. Every member's categories include
 * the profile's {@code BANK_COOP} (as the tracker's per-member totals do), so a co-op total counts it once.
 *
 * @param member     member UUID
 * @param name       last known name, or {@code null}
 * @param self       whether this is the caller
 * @param shared     whether the caller may compare with this member's tracked values: the caller, or a member who
 *                   shares the profile with them (co-op grants)
 * @param categories per category, in display order; every category the API can show is listed (state API_OFF when
 *                   hidden)
 * @param totals     sum over the OK categories
 * @param pets       the member's pets, most valuable (buy order) first
 */
public record NetworthApiMemberDto(String member, String name, boolean self, boolean shared,
        List<NetworthApiCategoryDto> categories, NetworthValues totals, List<NetworthApiPetDto> pets) {
}
