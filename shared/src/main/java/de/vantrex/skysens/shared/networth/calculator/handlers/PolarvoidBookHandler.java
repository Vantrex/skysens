/*
 * Ported from SkyHelper-Networth calculators/handlers/PolarvoidBook.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code POLARVOID_BOOK} ({@code polarvoid}). */
public final class PolarvoidBookHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("polarvoid") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("polarvoid");
        item.add(new Calculation("POLARVOID_BOOK", "POLARVOID_BOOK", prices.get("POLARVOID_BOOK") * count * ApplicationWorth.POLARVOID_BOOK, count));
    }
}
