/*
 * Ported from SkyHelper-Networth calculators/handlers/JalapenoBook.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code JALAPENO_BOOK} ({@code jalapeno_count}). */
public final class JalapenoBookHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("jalapeno_count") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("jalapeno_count");
        item.add(new Calculation("JALAPENO_BOOK", "JALAPENO_BOOK", prices.get("JALAPENO_BOOK") * count * ApplicationWorth.JALAPENO_BOOK, count));
    }
}
