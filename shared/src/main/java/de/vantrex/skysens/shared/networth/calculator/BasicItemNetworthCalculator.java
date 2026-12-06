/*
 * Ported from SkyHelper-Networth calculators/BasicItemNetworthCalculator.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator;

import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Values an id + amount (sack contents, essence): price x amount. */
public final class BasicItemNetworthCalculator {

    /** Whether the item is valued at all: a positive amount, and no rune in the non-cosmetic run. */
    public static boolean counts(String id, long amount, boolean nonCosmetic) {
        if (amount <= 0) {
            return false;
        }
        return !(nonCosmetic && id.startsWith("RUNE_"));
    }

    /** Market price x amount (0 if unpriced). */
    public static double price(String id, long amount, Prices prices) {
        return prices.get(id) * amount;
    }

    /** Essence ids read as "Wither Essence"; else the catalog name, the given name, or the id in title case. */
    public static String name(String id, CatalogItem catalogItem, String givenName) {
        if (id.contains("ESSENCE")) {
            List<String> words = Arrays.asList(Js.titleCase(id).split(" "));
            Collections.reverse(words);
            return String.join(" ", words);
        }
        if (catalogItem.name() != null && !catalogItem.name().isEmpty()) {
            return Js.stripFormatting(catalogItem.name());
        }
        if (givenName != null && !givenName.isEmpty()) {
            return Js.stripFormatting(givenName);
        }
        return Js.titleCase(id);
    }

    private BasicItemNetworthCalculator() {
    }
}
