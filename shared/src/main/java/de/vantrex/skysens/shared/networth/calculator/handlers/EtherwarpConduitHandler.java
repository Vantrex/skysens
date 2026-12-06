/*
 * Ported from SkyHelper-Networth calculators/handlers/EtherwarpConduit.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

/** Adds an applied {@code ETHERWARP_CONDUIT}. */
public final class EtherwarpConduitHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return Js.truthy(item.attr("ethermerge"));
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        item.add(new Calculation("ETHERWARP_CONDUIT", "ETHERWARP_CONDUIT", prices.get("ETHERWARP_CONDUIT") * ApplicationWorth.ETHERWARP, 1));
    }
}
