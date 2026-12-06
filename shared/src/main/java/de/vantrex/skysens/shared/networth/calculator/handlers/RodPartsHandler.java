/*
 * Ported from SkyHelper-Networth calculators/handlers/RodParts.js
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
import java.util.Map;

/** Adds rod parts (line, hook, sinker); a museum-donated part is a soulbound portion. */
public final class RodPartsHandler implements ItemHandler {

    private static final List<String> ROD_PART_TYPES = List.of("line", "hook", "sinker");

    @Override
    public boolean applies(SkyBlockItem item) {
        return ROD_PART_TYPES.stream().anyMatch(item.extraAttributes::containsKey);
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        for (String type : ROD_PART_TYPES) {
            Map<String, Object> part = Js.map(item.attr(type));
            if (part == null || !Js.truthy(part.get("part"))) {
                continue;
            }
            boolean soulbound = Js.truthy(part.get("donated_museum"));
            String id = Js.upper(Js.str(part.get("part")));
            Calculation line = new Calculation(id, "ROD_PART", prices.get(id) * ApplicationWorth.ROD_PART, 1, null,
                    soulbound);
            item.price += line.price();
            if (soulbound) {
                item.soulboundPortion += line.price();
            }
            item.calculation.add(line);
        }
    }
}
