/*
 * Ported from SkyHelper-Networth calculators/handlers/ArtOfWar.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Adds applied {@code THE_ART_OF_WAR} ({@code art_of_war_count}). */
public final class ArtOfWarHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.num("art_of_war_count") > 0;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double count = item.num("art_of_war_count");
        item.add(new Calculation("THE_ART_OF_WAR", "THE_ART_OF_WAR", prices.get("THE_ART_OF_WAR") * count * ApplicationWorth.ART_OF_WAR, count));
    }
}
