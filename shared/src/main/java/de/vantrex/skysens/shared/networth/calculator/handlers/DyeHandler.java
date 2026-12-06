/*
 * Ported from SkyHelper-Networth calculators/handlers/Dye.js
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

/** Adds an applied dye. Cosmetic. */
public final class DyeHandler implements ItemHandler {

    @Override
    public boolean isCosmetic() {
        return true;
    }

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.truthy(item.attr("dye_item"));
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        String dye = Js.str(item.attr("dye_item"));
        item.add(new Calculation(dye, "DYE", prices.get(Js.upper(dye)) * ApplicationWorth.DYE, 1));
    }
}
