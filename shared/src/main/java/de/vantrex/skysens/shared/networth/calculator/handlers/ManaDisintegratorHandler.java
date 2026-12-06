/*
 * Ported from SkyHelper-Networth calculators/handlers/ManaDisintegrator.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code MANA_DISINTEGRATOR} ({@code mana_disintegrator_count}). */
public final class ManaDisintegratorHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("mana_disintegrator_count") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("mana_disintegrator_count");
        item.add(new Calculation("MANA_DISINTEGRATOR", "MANA_DISINTEGRATOR", prices.get("MANA_DISINTEGRATOR") * count * ApplicationWorth.MANA_DISINTEGRATOR, count));
    }
}
