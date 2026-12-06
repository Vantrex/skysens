/*
 * Ported from SkyHelper-Networth calculators/handlers/ItemEnchantments.js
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

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Adds the enchantments on an item, Sil Ex for efficiency above 5, and enchantment upgrade items. */
public final class ItemEnchantmentsHandler implements ItemHandler {

    private record Upgrade(String upgradeItem, int tier, boolean oncePerItem) {
        Upgrade(String upgradeItem, int tier) {
            this(upgradeItem, tier, false);
        }
    }

    private static final List<Upgrade> TURBO_CROP_UPGRADES = List.of(
            new Upgrade("TURBO_GOURD", 6, true),
            new Upgrade("ENCHANTED_TURBO_GOURD", 7, true));

    private static final Map<String, List<Upgrade>> ENCHANTMENT_UPGRADES = Map.ofEntries(
            Map.entry("SCAVENGER", List.of(new Upgrade("GOLDEN_BOUNTY", 6))),
            Map.entry("PESTERMINATOR", List.of(new Upgrade("PESTHUNTING_GUIDE", 6))),
            Map.entry("LUCK_OF_THE_SEA", List.of(new Upgrade("GOLD_BOTTLE_CAP", 7))),
            Map.entry("PISCARY", List.of(new Upgrade("TROUBLED_BUBBLE", 7))),
            Map.entry("FRAIL", List.of(new Upgrade("SEVERED_PINCER", 7))),
            Map.entry("SPIKED_HOOK", List.of(new Upgrade("OCTOPUS_TENDRIL", 7))),
            Map.entry("CHARM", List.of(new Upgrade("CHAIN_END_TIMES", 6))),
            Map.entry("SMITE", List.of(new Upgrade("SEVERED_HAND", 7))),
            Map.entry("ENDER_SLAYER", List.of(new Upgrade("ENDSTONE_IDOL", 7))),
            Map.entry("BANE_OF_ARTHROPODS", List.of(new Upgrade("ENSNARED_SNAIL", 7))),
            Map.entry("VENOMOUS", List.of(new Upgrade("FATEFUL_STINGER", 7))),
            Map.entry("TURBO_WHEAT", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_CARROT", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_POTATO", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_PUMPKIN", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_MELON", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_MUSHROOMS", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_COCOA", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_CACTI", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_CANE", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_WARTS", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_SUNFLOWER", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_MOONFLOWER", TURBO_CROP_UPGRADES),
            Map.entry("TURBO_ROSE", TURBO_CROP_UPGRADES),
            Map.entry("THORNS", List.of(new Upgrade("PRICKLY_CREEPER", 4))),
            Map.entry("SCUBA", List.of(new Upgrade("VIBRANT_CORAL", 6))),
            Map.entry("FOREST_PLEDGE", List.of(new Upgrade("WATER_HYACINTH", 6))),
            Map.entry("KARMA", List.of(new Upgrade("FORESTS_FAVOR", 6))),
            Map.entry("STEALTH", List.of(new Upgrade("DISTANT_ECHO", 6))),
            Map.entry("BUTCHER", List.of(new Upgrade("NATURE_SPIRIT", 7))),
            Map.entry("CRITICAL", List.of(new Upgrade("POINTY_EYE", 7))));

    @Override
    public boolean applies(SkyBlockItem item) {
        return !"ENCHANTED_BOOK".equals(item.itemId) && Js.nonEmpty(Js.map(item.attr("enchantments")));
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        Set<String> appliedOncePerItemUpgrades = new HashSet<>();
        for (Map.Entry<String, Object> entry : Js.map(item.attr("enchantments")).entrySet()) {
            String name = Js.upper(entry.getKey());
            double value = Js.num(entry.getValue());

            List<String> blocked = Js.get(MiscConstants.BLOCKED_ENCHANTMENTS, item.itemId);
            if (blocked != null && blocked.contains(name)) {
                continue;
            }
            Integer ignored = MiscConstants.IGNORED_ENCHANTMENTS.get(name);
            if (ignored != null && ignored == value) {
                continue;
            }

            // Set stacking enchantments to 1 since that is the only value we track
            if (MiscConstants.STACKING_ENCHANTMENTS.contains(name)) {
                value = 1;
            }

            // Silex
            if ("EFFICIENCY".equals(name) && value >= 6 && !Js.in(MiscConstants.IGNORE_SILEX, item.itemId)) {
                double efficiencyLevel = value - ("STONK_PICKAXE".equals(item.itemId) ? 6 : 5);
                if (efficiencyLevel > 0) {
                    item.add(new Calculation("SIL_EX", "SILEX",
                            prices.get("SIL_EX") * efficiencyLevel * ApplicationWorth.SILEX, efficiencyLevel));
                }
            }

            for (Upgrade upgrade : ENCHANTMENT_UPGRADES.getOrDefault(name, List.of())) {
                if (value >= upgrade.tier()
                        && (!upgrade.oncePerItem() || !appliedOncePerItemUpgrades.contains(upgrade.upgradeItem()))) {
                    item.add(new Calculation(upgrade.upgradeItem(), "ENCHANTMENT_UPGRADE",
                            prices.get(upgrade.upgradeItem()) * ApplicationWorth.ENCHANTMENT_UPGRADES, 1));
                    if (upgrade.oncePerItem()) {
                        appliedOncePerItemUpgrades.add(upgrade.upgradeItem());
                    }
                }
            }

            String level = Js.str(value);
            Double worth = ApplicationWorth.ENCHANTMENTS_WORTH.get(name);
            double price = prices.get("ENCHANTMENT_" + name + "_" + level)
                    * (worth != null && worth != 0 ? worth : ApplicationWorth.ENCHANTMENTS);
            if (Js.truthy(price)) {
                item.add(new Calculation(name + "_" + level, "ENCHANTMENT", price, 1));
            }
        }
    }
}
