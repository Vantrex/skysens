/*
 * Ported from SkyHelper-Networth calculators/handlers/Enrichment.js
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

import java.util.OptionalDouble;

/** Adds an accessory enrichment, valued at the cheapest enrichment. */
public final class EnrichmentHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.truthy(item.attr("talisman_enrichment"));
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double enrichmentPrice = Double.POSITIVE_INFINITY;
        for (String enrichment : MiscConstants.ENRICHMENTS) {
            OptionalDouble price = prices.find(enrichment);
            enrichmentPrice = Math.min(enrichmentPrice, price.isPresent() ? price.getAsDouble() : Double.POSITIVE_INFINITY);
        }
        if (enrichmentPrice != Double.POSITIVE_INFINITY) {
            String id = Js.upper(Js.str(item.attr("talisman_enrichment")));
            item.add(new Calculation(id, "TALISMAN_ENRICHMENT", enrichmentPrice * ApplicationWorth.ENRICHMENT, 1));
        }
    }
}
