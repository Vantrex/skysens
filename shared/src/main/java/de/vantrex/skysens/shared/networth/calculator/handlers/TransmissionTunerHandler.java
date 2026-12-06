/*
 * Ported from SkyHelper-Networth calculators/handlers/TransmissionTuner.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code TRANSMISSION_TUNER} ({@code tuned_transmission}). */
public final class TransmissionTunerHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("tuned_transmission") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("tuned_transmission");
        item.add(new Calculation("TRANSMISSION_TUNER", "TRANSMISSION_TUNER", prices.get("TRANSMISSION_TUNER") * count * ApplicationWorth.TUNED_TRANSMISSION, count));
    }
}
