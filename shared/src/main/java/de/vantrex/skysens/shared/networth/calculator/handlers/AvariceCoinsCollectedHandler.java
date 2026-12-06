/*
 * Ported from SkyHelper-Networth calculators/handlers/AvariceCoinsCollected.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Crown of Avarice: base price between the 0 and 1B coins collected prices. */
public final class AvariceCoinsCollectedHandler implements ItemHandler {

    private static final double MAX_COINS = 1_000_000_000;

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("collected_coins") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double zeroPrice = prices.get("CROWN_OF_AVARICE");
        double billionPrice = prices.get("CROWN_OF_AVARICE_1B");
        double coinsCollected = Math.min(item.num("collected_coins"), MAX_COINS);
        double newPrice = zeroPrice + (billionPrice - zeroPrice) * (coinsCollected / MAX_COINS);

        item.basePrice = newPrice;
        item.calculation.add(new Calculation("CROWN_OF_AVARICE", "CROWN_OF_AVARICE", newPrice, coinsCollected));
    }
}
