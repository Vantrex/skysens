/*
 * Ported from SkyHelper-Networth calculators/handlers/ShensAuction.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** Items bought at Shen's Auction are worth at least a share of the price paid. */
public final class ShensAuctionHandler implements ItemHandler {

    @Override
    public boolean applies(SkyBlockItem item) {
        return item.extraAttributes.containsKey("price") && item.extraAttributes.containsKey("auction")
                && item.extraAttributes.containsKey("bid");
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        double pricePaid = item.num("price") * ApplicationWorth.SHENS_AUCTION_PRICE;
        if (pricePaid > item.basePrice) {
            item.basePrice = pricePaid;
            item.calculation.add(new Calculation(item.itemId, "SHENS_AUCTION", pricePaid, 1));
        }
    }
}
