/*
 * Ported from SkyHelper-Networth calculators/handlers/PocketSackInASack.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code POCKET_SACK_IN_A_SACK} ({@code sack_pss}). */
public final class PocketSackInASackHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("sack_pss") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("sack_pss");
        item.add(new Calculation("POCKET_SACK_IN_A_SACK", "POCKET_SACK_IN_A_SACK", prices.get("POCKET_SACK_IN_A_SACK") * count * ApplicationWorth.POCKET_SACK_IN_A_SACK, count));
    }
}
