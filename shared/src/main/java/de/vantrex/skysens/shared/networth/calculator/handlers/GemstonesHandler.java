/*
 * Ported from SkyHelper-Networth calculators/handlers/Gemstones.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.ItemHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.calculator.SkyBlockItem;
import de.vantrex.skysens.shared.networth.catalog.GemstoneSlot;
import de.vantrex.skysens.shared.networth.catalog.ItemCost;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.constants.MiscConstants;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Adds the gemstones in an item's slots, and for Divan's and Kuudra armor the cost of the unlocked slots.
 * Gemstone data: {@code gems} with {@code <SLOT>_<n>} = quality (or {@code {quality: ...}}), {@code <SLOT>_<n>_gem} =
 * the gem type for universal slot types, {@code unlocked_slots}; or SkyHelper's pre-parsed form
 * ({@code formatted}, {@code unlockedSlots}, {@code gems}).
 */
public final class GemstonesHandler implements ItemHandler {

    private static final Pattern DIVANS = Pattern.compile("^DIVAN_(HELMET|CHESTPLATE|LEGGINGS|BOOTS|PENDANT)$");
    private static final Pattern KUUDRA_ARMOR = Pattern.compile(
            "^((HOT|FIERY|BURNING|INFERNAL)_)?(AURORA|CRIMSON|TERROR|HOLLOW|FERVOR)_(HELMET|CHESTPLATE|LEGGINGS|BOOTS)$");

    private record Gem(Object type, Object tier, String slotType) {
    }

    @Override
    public boolean applies(SkyBlockItem item) {
        List<GemstoneSlot> slots = item.skyblockItem.gemstoneSlots();
        return Js.nonEmpty(Js.map(item.attr("gems"))) && slots != null && !slots.isEmpty();
    }

    @Override
    public void calculate(SkyBlockItem item, Prices prices) {
        List<String> unlockedSlots = new ArrayList<>();
        List<Gem> gems = new ArrayList<>();
        Map<String, Object> itemGems = Js.map(item.attr("gems"));

        if (Js.truthy(itemGems.get("formatted"))) {
            List<Object> preUnlocked = Js.list(itemGems.get("unlockedSlots"));
            if (preUnlocked != null) {
                preUnlocked.forEach(slot -> unlockedSlots.add(Js.str(slot)));
            }
            List<Object> preGems = Js.list(itemGems.get("gems"));
            if (preGems != null) {
                for (Object gem : preGems) {
                    Map<String, Object> gemMap = Js.map(gem);
                    if (gemMap != null) {
                        gems.add(new Gem(gemMap.get("type"), gemMap.get("tier"), Js.str(gemMap.get("slotType"))));
                    }
                }
            }
        } else {
            // https://github.com/HypixelDev/PublicAPI/discussions/549
            Map<String, Object> extraAttributesGems = new LinkedHashMap<>(itemGems);
            List<Object> unlocked = Js.list(itemGems.get("unlocked_slots"));
            List<Object> unlockedCopy = unlocked == null ? null : new ArrayList<>(unlocked);

            for (GemstoneSlot slot : item.skyblockItem.gemstoneSlots()) {
                String slotType = slot.slotType();
                if (slot.costs() != null && unlockedCopy != null) {
                    for (int index = 0; index < unlockedCopy.size(); index++) {
                        if (slotType != null && Js.str(unlockedCopy.get(index)).startsWith(slotType)) {
                            unlockedSlots.add(slotType);
                            unlockedCopy.remove(index);
                            break;
                        }
                    }
                }
                if (slot.costs() == null) {
                    unlockedSlots.add(slotType);
                }

                String key = null;
                for (String candidate : extraAttributesGems.keySet()) {
                    if (slotType != null && candidate.startsWith(slotType) && !candidate.endsWith("_gem")) {
                        key = candidate;
                        break;
                    }
                }
                if (key != null) {
                    Object type = Js.in(MiscConstants.GEMSTONE_SLOTS, slotType)
                            ? extraAttributesGems.get(key + "_gem")
                            : slotType;
                    Object value = extraAttributesGems.get(key);
                    Map<String, Object> valueMap = Js.map(value);
                    Object tier = valueMap != null ? valueMap.get("quality") : value;
                    gems.add(new Gem(type, tier, slotType));
                    extraAttributesGems.remove(key);
                    if (slot.costs() != null && unlockedCopy == null) {
                        unlockedSlots.add(slotType);
                    }
                }
            }
        }

        // Unlocked gemstone slots: currently just gemstone chambers
        boolean isDivans = item.baseItemId != null && DIVANS.matcher(item.baseItemId).matches();
        boolean isKuudraArmor = item.baseItemId != null && KUUDRA_ARMOR.matcher(item.baseItemId).matches();
        if (isDivans || isKuudraArmor) {
            double application = isDivans ? ApplicationWorth.GEMSTONE_CHAMBERS : ApplicationWorth.GEMSTONE_SLOTS;
            List<GemstoneSlot> gemstoneSlots = new ArrayList<>(item.skyblockItem.gemstoneSlots());
            for (String unlockedSlot : unlockedSlots) {
                int slotIndex = -1;
                for (int i = 0; i < gemstoneSlots.size(); i++) {
                    if (unlockedSlot.equals(gemstoneSlots.get(i).slotType())) {
                        slotIndex = i;
                        break;
                    }
                }
                if (slotIndex > -1) {
                    GemstoneSlot slot = gemstoneSlots.get(slotIndex);
                    double total = 0;
                    for (ItemCost cost : slot.costs() == null ? List.<ItemCost>of() : slot.costs()) {
                        if ("COINS".equals(cost.type())) {
                            total += cost.coins();
                        } else if ("ITEM".equals(cost.type()) && cost.itemId() != null) {
                            total += prices.get(Js.upper(cost.itemId())) * cost.amount();
                        }
                    }
                    item.add(new Calculation(unlockedSlot, "GEMSTONE_SLOT", total * application, 1));
                    gemstoneSlots.remove(slotIndex);
                }
            }
        }

        // Gemstones
        for (Gem gemstone : gems) {
            String id = Js.str(gemstone.tier()) + "_" + Js.str(gemstone.type()) + "_GEM";
            item.add(new Calculation(id, "GEMSTONE", prices.get(Js.upper(id)) * ApplicationWorth.GEMSTONE, 1));
        }
    }
}
