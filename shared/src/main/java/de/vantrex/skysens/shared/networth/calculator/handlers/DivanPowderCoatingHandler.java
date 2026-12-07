/*
 * Ported from SkyHelper-Networth calculators/handlers/DivanPowderCoating.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds an applied {@code DIVAN_POWDER_COATING}. */
public final class DivanPowderCoatingHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("divan_powder_coating") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        item.add(new Calculation("DIVAN_POWDER_COATING", "DIVAN_POWDER_COATING", prices.get("DIVAN_POWDER_COATING") * ApplicationWorth.DIVAN_POWDER_COATING, item.num("divan_powder_coating")));
    }
}
