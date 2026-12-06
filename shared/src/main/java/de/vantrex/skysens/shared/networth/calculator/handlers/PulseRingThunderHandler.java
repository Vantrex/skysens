/*
 * Ported from SkyHelper-Networth calculators/handlers/PulseRingThunder.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds the thunder bottles charged into a Pulse Ring. */
public final class PulseRingThunderHandler implements ItemHandler {

    private static final double MAX_THUNDER_CHARGE = 5_000_000;

    @Override
    public boolean applies(SkyBlockItem item) {
        return "PULSE_RING".equals(item.itemId) && item.num("thunder_charge") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double thunderUpgrades = Math.floor(Math.min(item.num("thunder_charge"), MAX_THUNDER_CHARGE) / 50_000);
        item.add(new Calculation("THUNDER_IN_A_BOTTLE", "THUNDER_CHARGE",
                prices.get("THUNDER_IN_A_BOTTLE") * thunderUpgrades * ApplicationWorth.THUNDER_IN_A_BOTTLE,
                thunderUpgrades));
    }
}
