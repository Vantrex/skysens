/*
 * Ported from SkyHelper-Networth calculators/handlers/EssenceStars.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.EssenceStarCosts;
import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.catalog.ItemCost;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.List;

/** Adds the essence (and item) cost of the item's stars, from the catalog's {@code upgrade_costs}. */
public final class EssenceStarsHandler implements ItemHandler {

    /** The star count: the higher of {@code dungeon_item_level} and {@code upgrade_level}, digits only. */
    static double upgradeLevel(SkyBlockItem item) {
        double dungeonItemLevel = Js.parseIntDigits(item.extraAttributes.getOrDefault("dungeon_item_level", 0L));
        double upgradeLevel = Js.parseIntDigits(item.extraAttributes.getOrDefault("upgrade_level", 0L));
        return Math.max(dungeonItemLevel, upgradeLevel);
    }

    @Override
    public boolean applies(SkyBlockItem item) {
        List<List<ItemCost>> costs = item.skyblockItem.upgradeCosts();
        return costs != null && !costs.isEmpty() && upgradeLevel(item) > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        int level = (int) upgradeLevel(item);
        List<?> costs = item.skyblockItem.upgradeCosts();
        item.price += EssenceStarCosts.starCosts(prices, item.calculation, costs.subList(0, Math.min(level, costs.size())),
                null);
    }
}
