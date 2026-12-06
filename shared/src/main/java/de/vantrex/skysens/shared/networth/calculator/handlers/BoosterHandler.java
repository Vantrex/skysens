/*
 * Ported from SkyHelper-Networth calculators/handlers/Booster.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.constants.PetConstants;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Adds applied boosters ({@code booster_tiers}, or the old {@code boosters} list). */
public final class BoosterHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.nonEmpty(Js.list(item.attr("boosters"))) || Js.nonEmpty(Js.map(item.attr("booster_tiers")));
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        Map<String, Object> boosterTiers = Js.map(item.attr("booster_tiers"));
        if (Js.nonEmpty(boosterTiers)) {
            for (Map.Entry<String, Object> entry : boosterTiers.entrySet()) {
                String booster = Js.upper(entry.getKey());
                double tier = Js.num(entry.getValue());
                List<String> boosterIds = new ArrayList<>();
                boosterIds.add(booster + "_BOOSTER");
                for (int t = 0; t < tier - 1; t++) {
                    boosterIds.add(booster + "_BOOSTER_" + tierName(t + 1));
                }
                for (String boosterId : boosterIds) {
                    double boosterPrice = prices.get(boosterId);
                    if (!Js.truthy(boosterPrice) && boosterId.endsWith("_BOOSTER")) {
                        boosterId = boosterId + "_COMMON";
                        boosterPrice = prices.get(boosterId);
                    }
                    if (Js.truthy(boosterPrice)) {
                        item.add(new Calculation(boosterId, "BOOSTER", boosterPrice * ApplicationWorth.BOOSTER, 1));
                    }
                }
            }
            return;
        }

        // Calculation using the old property
        for (Object booster : Js.list(item.attr("boosters"))) {
            String boosterId = Js.upper(Js.str(booster)) + "_BOOSTER";
            double boosterPrice = prices.get(boosterId);
            if (Js.truthy(boosterPrice)) {
                item.add(new Calculation(boosterId, "BOOSTER", boosterPrice * ApplicationWorth.BOOSTER, 1));
            }
        }
    }

    /** {@code TIERS.at(index)}: "undefined" past the end, as in JS. */
    private static String tierName(int index) {
        return index < PetConstants.TIERS.size() ? PetConstants.TIERS.get(index) : "undefined";
    }
}
