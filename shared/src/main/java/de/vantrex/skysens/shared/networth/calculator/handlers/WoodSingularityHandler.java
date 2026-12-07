/*
 * Ported from SkyHelper-Networth calculators/handlers/WoodSingularity.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code WOOD_SINGULARITY} ({@code wood_singularity_count}). */
public final class WoodSingularityHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("wood_singularity_count") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("wood_singularity_count");
        item.add(new Calculation("WOOD_SINGULARITY", "WOOD_SINGULARITY", prices.get("WOOD_SINGULARITY") * count * ApplicationWorth.WOOD_SINGULARITY, count));
    }
}
