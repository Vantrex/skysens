/*
 * Ported from SkyHelper-Networth calculators/helpers/PetNetworthHelper.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator;

import de.vantrex.skysens.shared.networth.constants.PetConstants;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The working state of one pet while its value is calculated (SkyHelper's {@code PetNetworthHelper}). Built from the
 * pet data ({@code petInfo}: {@code type}, {@code tier}, {@code exp}, {@code heldItem}, {@code skin},
 * {@code candyUsed}, {@code extra}).
 */
public final class Pet {

    /**
     * @param level      pet level
     * @param xpMax      XP from level 1 to the max level
     * @param xpMaxTo100 XP from level 1 to 100 ({@code NaN} for an unknown rarity)
     * @param xp         the pet's XP
     */
    public record Level(int level, double xpMax, double xpMaxTo100, double xp) {
    }

    public final Map<String, Object> petData;
    public final String type;
    /** The skin, or {@code null}. */
    public String skin;
    public final String basePetId;
    public final String petId;
    public Level level;
    public final String petName;

    public boolean nonCosmetic;
    public List<Calculation> calculation = new ArrayList<>();
    public double basePrice;
    public double price;

    /**
     * @throws IllegalArgumentException if {@code type}, {@code tier} or {@code exp} is missing
     */
    public Pet(Map<String, Object> petData) {
        if (petData == null || petData.get("type") == null || petData.get("tier") == null
                || petData.get("exp") == null) {
            throw new IllegalArgumentException("Invalid pet provided");
        }
        this.petData = petData;
        this.type = Js.str(petData.get("type"));
        this.skin = Js.truthy(petData.get("skin")) ? Js.str(petData.get("skin")) : null;
        this.basePetId = getTierName() + "_" + type;
        this.petId = basePetId + (skin != null ? "_SKINNED_" + skin : "");
        this.level = getPetLevel();
        String customName = PetConstants.CUSTOM_PET_NAMES.get(type);
        this.petName = "[Lvl " + level.level() + "] "
                + Js.titleCase(Js.str(getTierBoostedTierName()) + " " + (customName != null ? customName : Js.titleCase(type)))
                + (skin != null ? " ✦" : "");
    }

    /** {@code petData[key]}, or {@code null}. */
    public Object data(String key) {
        return petData.get(key);
    }

    public void add(Calculation line) {
        price += line.price();
        calculation.add(line);
    }

    public int getTier() {
        return PetConstants.TIERS.indexOf(getTierName());
    }

    public String getTierName() {
        return Js.str(petData.get("tier"));
    }

    public int getTierBoostedTier() {
        return "PET_ITEM_TIER_BOOST".equals(petData.get("heldItem")) && !"PHOENIX".equals(type)
                ? getTier() + 1
                : getTier();
    }

    /** The boosted tier's name, or {@code null} (JS {@code undefined}) outside the tier list. */
    public String getTierBoostedTierName() {
        int tier = getTierBoostedTier();
        return tier >= 0 && tier < PetConstants.TIERS.size() ? PetConstants.TIERS.get(tier) : null;
    }

    public boolean isSoulbound() {
        return PetConstants.SOULBOUND_PETS.contains(type);
    }

    public boolean isCosmetic() {
        return skin != null;
    }

    /** {@code LVL_1}, {@code LVL_100}, {@code LVL_200} prices; with a skin (all run) the higher of skinned and base. */
    public double[] getPetLevelPrices(Prices prices) {
        double lvl1 = prices.get("LVL_1_" + basePetId);
        double lvl100 = prices.get("LVL_100_" + basePetId);
        double lvl200 = prices.get("LVL_200_" + basePetId);

        if (skin != null && !nonCosmetic) {
            return new double[]{
                    Math.max(prices.get("LVL_1_" + petId), lvl1),
                    Math.max(prices.get("LVL_100_" + petId), lvl100),
                    Math.max(prices.get("LVL_200_" + petId), lvl200)};
        }
        return new double[]{lvl1, lvl100, lvl200};
    }

    /** Sets {@link #basePrice}: interpolated by XP below level 100, by level between 100 and 200. */
    public void getBasePrice(Prices prices) {
        double[] levelPrices = getPetLevelPrices(prices);
        double lvl1 = levelPrices[0];
        double lvl100 = levelPrices[1];
        double lvl200 = levelPrices[2];

        basePrice = level.level() <= 100 ? lvl100 : (Js.truthy(lvl200) ? lvl200 : lvl100);

        if (level.level() < 100 && Js.truthy(level.xpMax())) {
            double baseFormula = (lvl100 - lvl1) / level.xpMaxTo100();
            if (Js.truthy(baseFormula)) {
                basePrice = baseFormula * level.xp() + lvl1;
            }
        }

        if (level.level() > 100 && level.level() < 200) {
            // SkyHelper: level.toString().slice(1), i.e. the level above 100
            int levelAbove100 = level.level() - 100;
            double baseFormula = (lvl200 - lvl100) / 100;
            if (Js.truthy(baseFormula)) {
                basePrice = baseFormula * levelAbove100 + lvl100;
            }
        }
    }

    /** The price id of the pet ({@code LVL_200_...}, {@code LVL_100_...} or {@code LVL_1_...}). */
    public String getPetId(Prices prices) {
        double[] levelPrices = getPetLevelPrices(prices);
        if (Js.truthy(levelPrices[2])) {
            return "LVL_200_" + petId;
        }
        return Js.truthy(levelPrices[1]) ? "LVL_100_" + petId : "LVL_1_" + petId;
    }

    /** The level from the XP, as SkyHelper (an unknown rarity gives the max level). */
    public Level getPetLevel() {
        int maxPetLevel = PetConstants.SPECIAL_LEVELS.getOrDefault(type, 100);
        String rarity = "BINGO".equals(type) ? "COMMON" : getTierBoostedTierName();
        Integer petOffset = rarity == null ? null : PetConstants.RARITY_OFFSET.get(rarity);
        long[] petLevels = slice(petOffset, maxPetLevel);
        double exp = Js.num(petData.get("exp"));

        int level = 1;
        double totalExp = 0;
        for (int i = 0; i < maxPetLevel; i++) {
            // Past the slice JS adds undefined: the total becomes NaN and never breaks the loop
            totalExp = i < petLevels.length ? totalExp + petLevels[i] : Double.NaN;
            if (totalExp > exp) {
                break;
            }
            level++;
        }

        double xpMax = 0;
        for (long xp : petLevels) {
            xpMax += xp;
        }
        Long xpMaxTo100 = rarity == null ? null : PetConstants.XP_TO_LEVEL_100.get(rarity);
        return new Level(Math.min(level, maxPetLevel), xpMax, xpMaxTo100 == null ? Double.NaN : xpMaxTo100, exp);
    }

    /** {@code LEVELS.slice(offset, offset + maxPetLevel - 1)}; empty for an unknown rarity. */
    private static long[] slice(Integer offset, int maxPetLevel) {
        if (offset == null) {
            return new long[0];
        }
        int from = Math.min(offset, PetConstants.LEVELS.length);
        int to = Math.min(offset + maxPetLevel - 1, PetConstants.LEVELS.length);
        long[] out = new long[Math.max(0, to - from)];
        System.arraycopy(PetConstants.LEVELS, from, out, 0, out.length);
        return out;
    }
}
