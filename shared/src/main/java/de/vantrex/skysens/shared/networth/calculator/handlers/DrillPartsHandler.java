/*
 * Ported from SkyHelper-Networth calculators/handlers/DrillParts.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.List;

/** Adds drill parts (upgrade module, fuel tank, engine). */
public final class DrillPartsHandler implements ItemHandler {

    private static final List<String> DRILL_PART_TYPES = List.of("drill_part_upgrade_module", "drill_part_fuel_tank",
            "drill_part_engine");

    @Override
    public boolean applies(SkyBlockItem item) {
        return DRILL_PART_TYPES.stream().anyMatch(item.extraAttributes::containsKey);
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        for (String type : DRILL_PART_TYPES) {
            Object part = item.attr(type);
            if (Js.truthy(part)) {
                String id = Js.upper(Js.str(part));
                item.add(new Calculation(id, "DRILL_PART", prices.get(id) * ApplicationWorth.DRILL_PART, 1));
            }
        }
    }
}
