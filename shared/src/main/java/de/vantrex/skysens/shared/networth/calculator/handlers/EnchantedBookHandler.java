/*
 * Ported from SkyHelper-Networth calculators/handlers/EnchantedBook.js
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

import java.util.Map;

/** Enchanted books: the base price is the sum of the enchantments; a single-enchantment book takes its name. */
public final class EnchantedBookHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return "ENCHANTED_BOOK".equals(item.itemId) && Js.nonEmpty(Js.map(item.attr("enchantments")));
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        Map<String, Object> enchantments = Js.map(item.attr("enchantments"));
        boolean isSingleEnchantBook = enchantments.size() == 1;
        double enchantmentPrice = 0;
        for (Map.Entry<String, Object> entry : enchantments.entrySet()) {
            String name = entry.getKey();
            String value = Js.str(entry.getValue());
            double price = prices.get("ENCHANTMENT_" + Js.upper(name) + "_" + value);
            if (!Js.truthy(price)) {
                continue;
            }

            Calculation line = new Calculation(Js.upper(name + "_" + value), "ENCHANT",
                    price * (isSingleEnchantBook ? 1 : ApplicationWorth.ENCHANTMENTS), 1);
            enchantmentPrice += line.price();
            item.calculation.add(line);

            if (isSingleEnchantBook) {
                String special = MiscConstants.SPECIAL_ENCHANTMENT_NAMES.get(name);
                item.itemName = special != null ? special : Js.titleCase(name.replace('_', ' '));
            }
        }

        if (Js.truthy(enchantmentPrice)) {
            item.basePrice = enchantmentPrice;
        }
    }
}
