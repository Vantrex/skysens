/*
 * Ported from SkyHelper-Networth calculators/handlers/MasterStars.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.constants.MiscConstants;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds master stars (stars 6 to 10) to dungeon items with at most 5 essence stars. */
public final class MasterStarsHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.skyblockItem.upgradeCosts() != null && EssenceStarsHandler.upgradeLevel(item) > 5;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        int starsUsed = (int) Math.min(EssenceStarsHandler.upgradeLevel(item) - 5, 5);
        if (item.skyblockItem.upgradeCosts().size() <= 5) {
            for (int star = 0; star < starsUsed; star++) {
                String id = MiscConstants.MASTER_STARS.get(star);
                item.add(new Calculation(id, "MASTER_STAR", prices.get(id) * ApplicationWorth.MASTER_STAR, 1));
            }
        }
    }
}
