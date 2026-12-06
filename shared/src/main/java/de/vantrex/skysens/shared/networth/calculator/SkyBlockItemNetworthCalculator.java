/*
 * Ported from SkyHelper-Networth calculators/SkyBlockItemNetworthCalculator.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator;

import java.util.Optional;

/** Values one SkyBlock item: base price plus all applicable handlers. */
public final class SkyBlockItemNetworthCalculator {

    /**
     * Runs the base price and the handlers on {@code item}.
     *
     * @return the item with its {@code basePrice}, {@code price} (modifiers) and {@code calculation} set, or empty if
     *         the item is cosmetic and {@code nonCosmetic} is set
     */
    public static Optional<SkyBlockItem> calculate(SkyBlockItem item, Prices prices, boolean nonCosmetic) {
        item.nonCosmetic = nonCosmetic;
        if (nonCosmetic && item.isCosmetic()) {
            return Optional.empty();
        }

        item.getBasePrice(prices);
        item.price = 0;
        item.soulboundPortion = 0;
        item.calculation.clear();

        for (ItemHandler handler : Handlers.ITEM_HANDLERS) {
            if (!handler.applies(item)) {
                continue;
            }
            // Cosmetic handlers are skipped in the non-cosmetic run
            if (handler.isCosmetic() && nonCosmetic) {
                continue;
            }
            handler.calculate(item, prices);
        }

        if (item.isCosmetic() && nonCosmetic) {
            return Optional.empty();
        }
        return Optional.of(item);
    }

    private SkyBlockItemNetworthCalculator() {
    }
}
