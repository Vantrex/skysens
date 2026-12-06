/*
 * Ported from SkyHelper-Networth calculators/handlers/Prestige.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.EssenceStarCosts;
import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.constants.Prestiges;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

/**
 * A prestiged Kuudra armor piece without its own price is worth the item it was prestiged from plus the stars and
 * prestige costs on the way.
 */
public final class PrestigeHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.get(Prestiges.PRESTIGES, item.itemId) != null;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        if (prices.has(item.itemId)) {
            return;
        }

        for (String prestigeItem : Prestiges.PRESTIGES.get(item.itemId)) {
            CatalogItem foundItem = item.catalog.find(prestigeItem).orElse(null);
            if (foundItem != null && foundItem.upgradeCosts() != null) {
                item.price += EssenceStarCosts.starCosts(prices, item.calculation, foundItem.upgradeCosts(), prestigeItem);
            }
            if (foundItem != null && foundItem.prestigeCosts() != null) {
                item.price += EssenceStarCosts.starCosts(prices, item.calculation, foundItem.prestigeCosts(), prestigeItem);
            }
            if (prices.has(prestigeItem)) {
                item.add(new Calculation(prestigeItem, "BASE_PRESTIGE_ITEM", prices.get(prestigeItem), 1));
                break;
            }
        }
    }
}
