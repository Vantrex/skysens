/*
 * Ported from SkyHelper-Networth helper/essenceStars.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator;

import de.vantrex.skysens.shared.networth.catalog.ItemCost;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

import java.util.ArrayList;
import java.util.List;

/** Prices essence stars and prestige costs from the catalog's cost lists. */
public final class EssenceStarCosts {

    /** One star's or prestige's cost, or {@code null} if the essence/item has no price. */
    static Calculation starCost(Prices prices, ItemCost upgrade, int star) {
        boolean essence = upgrade.essenceType() != null && !upgrade.essenceType().isEmpty();
        double upgradePrice = essence ? prices.get("ESSENCE_" + upgrade.essenceType()) : prices.get(upgrade.itemId());
        if (upgradePrice == 0 || Double.isNaN(upgradePrice)) {
            return null;
        }
        return new Calculation(
                essence ? upgrade.essenceType() + "_ESSENCE" : upgrade.itemId(),
                star > 0 ? "STAR" : "PRESTIGE",
                upgrade.amount() * upgradePrice * (essence ? ApplicationWorth.ESSENCE : 1),
                upgrade.amount(),
                star > 0 ? star : null,
                false);
    }

    /**
     * Prices a list of upgrades. Each element is either a list of {@link ItemCost} (one essence star, numbered) or a
     * single {@link ItemCost} (a prestige cost, unnumbered). Without {@code prestigeItem} every priced cost is added
     * as its own line; with it, all costs are summed into one {@code PRESTIGE}/{@code STARS} line for that item, but
     * only if the first cost has a price (as SkyHelper).
     *
     * @return the coins added
     */
    public static double starCosts(Prices prices, List<Calculation> calculation, List<?> upgrades,
            String prestigeItem) {
        double price = 0;
        int star = 0;
        List<Calculation> datas = new ArrayList<>();
        for (Object upgrade : upgrades) {
            star++;
            if (upgrade instanceof List<?> costs) {
                for (Object cost : costs) {
                    Calculation data = cost instanceof ItemCost itemCost ? starCost(prices, itemCost, star) : null;
                    datas.add(data);
                    if (prestigeItem == null && data != null) {
                        price += data.price();
                        calculation.add(data);
                    }
                }
            } else if (upgrade instanceof ItemCost itemCost) {
                Calculation data = starCost(prices, itemCost, 0);
                datas.add(data);
                if (prestigeItem == null && data != null) {
                    price += data.price();
                    calculation.add(data);
                }
            }
        }

        if (prestigeItem != null && !datas.isEmpty() && datas.getFirst() != null) {
            boolean prestige = "PRESTIGE".equals(datas.getFirst().type());
            double total = 0;
            for (Calculation data : datas) {
                total += data == null ? 0 : data.price();
            }
            price += total;
            calculation.add(new Calculation(prestigeItem, prestige ? "PRESTIGE" : "STARS", total, prestige ? 1 : star));
        }
        return price;
    }

    private EssenceStarCosts() {
    }
}
