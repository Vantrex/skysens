/*
 * Ported from SkyHelper-Networth calculators/handlers/ArtOfPeace.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code THE_ART_OF_PEACE} ({@code artOfPeaceApplied}). */
public final class ArtOfPeaceHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("artOfPeaceApplied") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("artOfPeaceApplied");
        item.add(new Calculation("THE_ART_OF_PEACE", "THE_ART_OF_PEACE", prices.get("THE_ART_OF_PEACE") * count * ApplicationWorth.ART_OF_PEACE, count));
    }
}
