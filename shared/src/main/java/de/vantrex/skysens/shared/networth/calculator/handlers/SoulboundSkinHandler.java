/*
 * Ported from SkyHelper-Networth calculators/handlers/SoulboundSkin.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

/** A soulbound skin applied to a tradeable item adds part of the skin's price. Cosmetic. */
public final class SoulboundSkinHandler implements ItemHandler {

    @Override
    public boolean isCosmetic() {
        return true;
    }

    @Override
    public boolean applies(SkyBlockItem item) {
        Object skin = item.attr("skin");
        return Js.truthy(skin) && item.itemId != null && !item.itemId.contains(Js.str(skin)) && item.isSoulbound()
                && !item.nonCosmetic;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        String skin = Js.str(item.attr("skin"));
        if (!prices.has(skin)) {
            return;
        }
        item.add(new Calculation(skin, "SOULBOUND_SKIN", prices.get(skin) * ApplicationWorth.SOULBOUND_SKINS, 1));
    }
}
