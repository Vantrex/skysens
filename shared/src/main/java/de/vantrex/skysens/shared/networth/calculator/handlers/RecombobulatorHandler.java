/*
 * Ported from SkyHelper-Networth calculators/handlers/Recombobulator.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.constants.MiscConstants;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

/** Adds a recombobulator where it is worth something (enchanted items, accessories, allowed categories). */
public final class RecombobulatorHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        boolean hasEnchantments = Js.nonEmpty(Js.map(item.attr("enchantments")));
        boolean allowsRecomb = Js.in(MiscConstants.ALLOWED_RECOMBOBULATED_CATEGORIES, item.skyblockItem.category())
                || Js.in(MiscConstants.ALLOWED_RECOMBOBULATED_IDS, item.itemId);
        String lastLoreLine = item.lastLoreLine() == null ? "" : item.lastLoreLine();
        boolean isAccessory = lastLoreLine.contains("ACCESSORY") || lastLoreLine.contains("HATCESSORY");
        return item.isRecombobulated() && (hasEnchantments || allowsRecomb || isAccessory);
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double worth = "BONE_BOOMERANG".equals(item.itemId)
                ? ApplicationWorth.RECOMBOBULATOR * 0.5
                : ApplicationWorth.RECOMBOBULATOR;
        item.add(new Calculation("RECOMBOBULATOR_3000", "RECOMBOBULATOR_3000",
                prices.get("RECOMBOBULATOR_3000") * worth, 1));
    }
}
