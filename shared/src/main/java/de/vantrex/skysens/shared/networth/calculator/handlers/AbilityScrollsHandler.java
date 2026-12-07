/*
 * Ported from SkyHelper-Networth calculators/handlers/AbilityScrolls.js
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

/** Adds applied ability scrolls ({@code ability_scroll}, e.g. the Hyperion scrolls). */
public final class AbilityScrollsHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        List<Object> scrolls = Js.list(item.attr("ability_scroll"));
        return scrolls != null && !scrolls.isEmpty();
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        for (Object scroll : Js.list(item.attr("ability_scroll"))) {
            String id = Js.str(scroll);
            item.add(new Calculation(id, "ABILITY_SCROLL", prices.get(Js.upper(id)) * ApplicationWorth.ABILITY_SCROLL, 1));
        }
    }
}
