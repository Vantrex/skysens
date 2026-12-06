/*
 * Ported from SkyHelper-Networth calculators/handlers/Overclocker3000.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code OVERCLOCKER_3000} ({@code levelable_overclocks}). */
public final class Overclocker3000Handler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("levelable_overclocks") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("levelable_overclocks");
        item.add(new Calculation("OVERCLOCKER_3000", "OVERCLOCKER_3000", prices.get("OVERCLOCKER_3000") * count * ApplicationWorth.OVERCLOCKER_3000, count));
    }
}
