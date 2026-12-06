package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * {@code prestige} of one item in Hypixel's items resource.
 *
 * @param itemId the item id this item prestiges to ({@code item_id})
 * @param costs  prestige {@code costs}, or {@code null}
 */
public record NetworthPrestige(String itemId, List<NetworthItemCost> costs) {
}
