/*
 * Ported from SkyHelper-Networth calculators/handlers/GemstonePowerScroll.js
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

/** Adds an applied gemstone power scroll. */
public final class GemstonePowerScrollHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.truthy(item.attr("power_ability_scroll"));
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        String id = Js.str(item.attr("power_ability_scroll"));
        item.add(new Calculation(id, "GEMSTONE_POWER_SCROLL",
                prices.get(id) * ApplicationWorth.GEMSTONE_POWER_SCROLL, 1));
    }
}
