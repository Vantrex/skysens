/*
 * Ported from SkyHelper-Networth calculators/handlers/FarmingForDummies.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code FARMING_FOR_DUMMIES} ({@code farming_for_dummies_count}). */
public final class FarmingForDummiesHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("farming_for_dummies_count") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("farming_for_dummies_count");
        item.add(new Calculation("FARMING_FOR_DUMMIES", "FARMING_FOR_DUMMIES", prices.get("FARMING_FOR_DUMMIES") * count * ApplicationWorth.FARMING_FOR_DUMMIES, count));
    }
}
