/*
 * Ported from SkyHelper-Networth calculators/handlers/MidasWeapon.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.Map;

/** Midas weapons bought at the maximum bid are worth their max-bid price. */
public final class MidasWeaponHandler implements ItemHandler {

    private record Midas(double maxBid, String type) {
    }

    private static final Map<String, Midas> MIDAS_SWORDS = Map.of(
            "MIDAS_SWORD", new Midas(50_000_000, "MIDAS_SWORD_50M"),
            "STARRED_MIDAS_SWORD", new Midas(250_000_000, "STARRED_MIDAS_SWORD_250M"),
            "MIDAS_STAFF", new Midas(100_000_000, "MIDAS_STAFF_100M"),
            "STARRED_MIDAS_STAFF", new Midas(500_000_000, "STARRED_MIDAS_STAFF_500M"));

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.get(MIDAS_SWORDS, item.itemId) != null;
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        Midas midas = MIDAS_SWORDS.get(item.itemId);
        double winningBid = Js.numOrZero(item.attr("winning_bid"));
        double additionalCoins = Js.numOrZero(item.attr("additional_coins"));

        // If max price paid; otherwise the normal AH price stays
        if (winningBid + additionalCoins >= midas.maxBid() && prices.has(midas.type())) {
            Calculation line = new Calculation(item.itemId, midas.type(), prices.get(midas.type()), 1);
            item.basePrice = line.price();
            item.calculation.add(line);
        }
    }
}
