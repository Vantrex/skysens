package de.vantrex.skysens.client.features.garden;

import de.vantrex.skysens.client.skyblock.reward.RewardBlock;
import de.vantrex.skysens.client.skyblock.reward.RewardLine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GardenTest {

    private static final Map<String, Double> PRICES = Map.of("Flowering Bouquet", 50_000.0, "Enchanted Hay Bale", 1_000.0,
            "Wheat", 5.0);
    private static final BiFunction<String, Integer, OptionalDouble> PRICE = (name, amount) ->
            PRICES.containsKey(name) ? OptionalDouble.of(PRICES.get(name) * amount) : OptionalDouble.empty();

    @Test
    void pestKillRules() {
        assertTrue(PestKills.isKill("SLUG", "ENCHANTED_RED_MUSHROOM"));
        assertFalse(PestKills.isKill("SLUG", "OVERCLOCKER_3000"));
        assertFalse(PestKills.isKill("FIELD_MOUSE", "HONEY_JAR"));
        assertTrue(PestKills.isKill("FIELD_MOUSE", "DUNG"));
        assertTrue(PestKills.isKill("LUNAR_MOTH", "ENCHANTED_SUNFLOWER"));
        assertFalse(PestKills.isKill("LUNAR_MOTH", "ENCHANTED_MELON"));
    }

    /** Captured by the user (2026-12), with SkyHanni's additions; lore lines arrive stripped and trimmed. */
    @Test
    void capturedOfferLore() {
        // verbatim, including the hover name; the "- ..." line and "(paying 1.5k per)" come from another mod
        final VisitorOffer offer = VisitorOffer.parse(List.of("Accept Offer", "Items Required:", " Enchanted Sunflower x246",
                "- 39.360x Sunflower (in 1m 5s)", "", "Rewards:", " +4.7k Farming XP", " +30 Garden Experience",
                " +54 Copper (paying 1.5k per)", " Honey Jar", "", "Missing items to accept!"));
        assertEquals(List.of(new RewardLine.Item("Enchanted Sunflower", 246)), offer.required());
    }

    @Test
    void requiredCountWithSuffix() {
        assertEquals(List.of(new RewardLine.Item("Wheat", 64)),
                VisitorOffer.parse(List.of("Items Required:", "Wheat x64 (1.2k coins)", "")).required());
    }

    @Test
    void offerLore() {
        final VisitorOffer offer = VisitorOffer.parse(List.of("Items Required:", " Enchanted Hay Bale x5", " Wheat x64", "",
                "Rewards:", " +12k Farming XP", " +69 Copper", "", "Click to give!"));
        assertEquals(List.of(new RewardLine.Item("Enchanted Hay Bale", 5), new RewardLine.Item("Wheat", 64)), offer.required());
        assertNull(VisitorOffer.parse(List.of("Click to refuse!")));
    }

    @Test
    void visitorValue() {
        final RewardBlock block = new RewardBlock(RewardBlock.Kind.VISITOR, "Madame Eleanor Q. Goldsworth III", "LEGENDARY",
                List.of("+75 Garden Experience", "+95.7k Farming XP", "+299 Copper", "+3 Bits", "Flowering Bouquet"));
        final VisitorOffer offer = new VisitorOffer(List.of(new RewardLine.Item("Enchanted Hay Bale", 5),
                new RewardLine.Item("Wheat", 64)));
        final VisitorValue value = VisitorValue.of(block, offer, PRICE);
        assertEquals(50_000, value.revenue());
        assertEquals(5_320, value.cost());
        assertTrue(value.costKnown());
        assertEquals(299, value.copper());
        assertEquals(3, value.bits());
        assertEquals(44_680, value.profit());
        final VisitorValue unseen = VisitorValue.of(block, null, PRICE);
        assertFalse(unseen.costKnown());
        assertEquals(50_000, unseen.profit());
    }

}
