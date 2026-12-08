package de.vantrex.skysens.client.skyblock.bazaar;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BazaarTaxMenuTest {

    private static final List<BazaarTaxMenu.Slot> SHOP = List.of(
            new BazaarTaxMenu.Slot("Booster Cookie", List.of("Your Tax Rate: 99%")),
            new BazaarTaxMenu.Slot("Bazaar Flipper III", List.of("Your Limit: 14 + 7 orders", "Your Tax Rate: 1.125%",
                    "Each tier: +7 orders & -0.125% tax")));

    @Test
    void readsTheRateOfTheBazaarFlipperItem() {
        assertEquals(1.125, BazaarTaxMenu.read("Community Shop", SHOP).getAsDouble());
    }

    @Test
    void readsWholePercentRates() {
        assertEquals(1.0, BazaarTaxMenu.read("Community Shop",
                List.of(new BazaarTaxMenu.Slot("Bazaar Flipper", List.of("Your Tax Rate: 1%")))).getAsDouble());
    }

    @Test
    void ignoresOtherMenusAndItemsWithoutTheLine() {
        assertTrue(BazaarTaxMenu.read("Bazaar", SHOP).isEmpty());
        assertTrue(BazaarTaxMenu.read("Community Shop", List.of(new BazaarTaxMenu.Slot("Bazaar Flipper", List.of("Maxed")))).isEmpty());
    }

}
