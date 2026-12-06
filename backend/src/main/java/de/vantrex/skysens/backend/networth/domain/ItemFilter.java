package de.vantrex.skysens.backend.networth.domain;

import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;

/**
 * Which items {@code GET /networth/items} lists and by which value it sorts them.
 *
 * <p>The sort value is the {@code mode}'s value of the run ({@code nonCosmetic}: the non-cosmetic one). With
 * {@code noSoulbound} soulbound items are left out and the soulbound portion of the others is subtracted; in the
 * non-cosmetic run that portion is scaled by non-cosmetic / value (the per-item approximation of networth.md).
 *
 * @param mode        buy order or insta buy
 * @param nonCosmetic sort by the non-cosmetic value
 * @param noSoulbound leave soulbound out
 * @param container   only this container, or {@code null}
 */
public record ItemFilter(NetworthPriceMode mode, boolean nonCosmetic, boolean noSoulbound, String container) {
}
