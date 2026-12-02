package de.vantrex.skysens.client.features.dungeon;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Lore of the Kuudra "Open Reward Chest" button as Odin's Vesuvius parser expects it (not a user capture). */
class RewardChestCostTest {

    @Test
    void paidKuudraChestCostsTheKey() {
        final RewardChestFeature.SeenCost cost = RewardChestFeature.readCost(List.of("Contents", "Crimson Essence x500",
                "Enchanted Book (Fatal Tempo V)", "Kuudra Teeth x3", "Heavy Pearl x1", "Cost", "Fiery Kuudra Key", "Click to open!"));
        assertEquals(0, cost.coins());
        assertEquals(List.of("Fiery Kuudra Key"), cost.keys());
        assertEquals(KuudraTier.FIERY, KuudraTier.ofKey(cost.keys().get(0)));
    }

    @Test
    void freeKuudraChestHasNoKey() {
        final RewardChestFeature.SeenCost cost = RewardChestFeature.readCost(List.of("Contents", "Crimson Essence x100",
                "Cost", "FREE", "Already opened!"));
        assertEquals(List.of(), cost.keys());
        assertEquals(0, cost.coins());
    }

    @Test
    void loreWithoutCostIsNotACost() {
        assertNull(RewardChestFeature.readCost(List.of("Contents", "Crimson Essence x100", "Click to open!")));
    }

    @Test
    void freeChestCostIsCaseInsensitive() {
        assertEquals(List.of(), RewardChestFeature.readCost(List.of("Cost", "Free", "Click to open!")).keys());
    }

    @Test
    void tierFromInfoItemLore() {
        assertEquals(KuudraTier.INFERNAL, KuudraTier.ofInfoLore(List.of("Bazaar Buy Price: 5 Coins", "Infernal Tier Kuudra")));
        assertEquals(KuudraTier.HOT, KuudraTier.ofInfoLore(List.of("Hot Kuudra Key")));
        assertNull(KuudraTier.ofInfoLore(List.of("Fiery Sword", "Click to open!")));
    }
}
