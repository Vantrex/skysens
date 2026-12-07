package de.vantrex.skysens.backend.networth.domain;

import java.util.UUID;

/**
 * A row of the current item set ({@code networth_item}).
 *
 * @param owner the player whose item it is
 * @see ItemChange for the other fields
 */
public record StoredItem(UUID owner, String identity, String itemId, String name, String container, long count,
        double valueBo, double valueIb, double ncBo, double ncIb, double soulboundBo, double soulboundIb,
        boolean soulbound, boolean cosmetic, boolean unpriced, Integer level) {
}
