/*
 * Ported from SkyHelper-Networth calculators/handlers/Reforge.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.constants.Reforges;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

/** Adds the reforge stone of the item's reforge (not for accessories). */
public final class ReforgeHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.truthy(item.attr("modifier")) && !"ACCESSORY".equals(item.skyblockItem.category());
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        String stone = Reforges.REFORGES.get(Js.str(item.attr("modifier")));
        if (stone != null) {
            item.add(new Calculation(stone, "REFORGE", prices.get(stone) * ApplicationWorth.REFORGE, 1));
        }
    }
}
