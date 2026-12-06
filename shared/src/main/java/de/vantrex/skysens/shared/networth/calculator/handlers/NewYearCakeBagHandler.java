/*
 * Ported from SkyHelper-Networth calculators/handlers/NewYearCakeBag.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.List;

/** Adds the cakes in a New Year Cake Bag ({@code new_year_cake_bag_years}, decoded by the caller). */
public final class NewYearCakeBagHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.nonEmpty(Js.list(item.attr("new_year_cake_bag_years")));
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double cakesPrice = 0;
        List<Object> years = Js.list(item.attr("new_year_cake_bag_years"));
        for (Object year : years) {
            cakesPrice += prices.get("NEW_YEAR_CAKE_" + Js.str(year));
        }
        item.add(new Calculation("NEW_YEAR_CAKES", "NEW_YEAR_CAKES", cakesPrice, 1));
    }
}
