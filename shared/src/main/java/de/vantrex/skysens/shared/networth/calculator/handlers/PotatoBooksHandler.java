/*
 * Ported from SkyHelper-Networth calculators/handlers/PotatoBooks.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds hot potato books (up to 10) and fuming potato books (above 10). */
public final class PotatoBooksHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("hot_potato_count") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double potatoBookCount = item.num("hot_potato_count");
        double hotPotatoBookCount = Math.min(potatoBookCount, 10);
        Calculation hot = new Calculation("HOT_POTATO_BOOK", "HOT_POTATO_BOOK",
                prices.get("HOT_POTATO_BOOK") * hotPotatoBookCount * ApplicationWorth.HOT_POTATO_BOOK, hotPotatoBookCount);

        if (potatoBookCount > 10) {
            double fumingPotatoBookCount = potatoBookCount - 10;
            item.add(new Calculation("FUMING_POTATO_BOOK", "FUMING_POTATO_BOOK",
                    prices.get("FUMING_POTATO_BOOK") * fumingPotatoBookCount * ApplicationWorth.FUMING_POTATO_BOOK,
                    fumingPotatoBookCount));
        }

        item.add(hot);
    }
}
