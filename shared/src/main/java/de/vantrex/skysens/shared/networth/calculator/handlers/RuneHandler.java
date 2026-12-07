/*
 * Ported from SkyHelper-Networth calculators/handlers/Rune.js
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

import java.util.Map;

/** Adds a rune applied to an item. Cosmetic. */
public final class RuneHandler implements ItemHandler {

    @Override
    public boolean isCosmetic() {
        return true;
    }

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.nonEmpty(Js.map(item.attr("runes"))) && item.itemId != null && !item.itemId.startsWith("RUNE");
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        Map.Entry<String, Object> rune = Js.map(item.attr("runes")).entrySet().iterator().next();
        String runeId = "RUNE_" + rune.getKey() + "_" + Js.str(rune.getValue());
        if (prices.has(runeId)) {
            item.add(new Calculation(runeId, "RUNE", prices.get(runeId) * ApplicationWorth.RUNES, 1));
        }
    }
}
