/*
 * Ported from SkyHelper-Networth calculators/handlers/Pickonimbus.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** A used Pickonimbus is worth its remaining durability share. */
public final class PickonimbusHandler implements ItemHandler {

    private static final double PICKONIMBUS_DURABILITY = 2000;

    @Override
    public boolean applies(SkyBlockItem item) {
        return "PICKONIMBUS".equals(item.itemId) && item.num("pickonimbus_durability") < PICKONIMBUS_DURABILITY;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double durability = item.num("pickonimbus_durability");
        double reduction = durability / PICKONIMBUS_DURABILITY;
        item.add(new Calculation("PICKONIMBUS_DURABLITY", "PICKONIMBUS", item.basePrice * (reduction - 1),
                PICKONIMBUS_DURABILITY - durability));
    }
}
