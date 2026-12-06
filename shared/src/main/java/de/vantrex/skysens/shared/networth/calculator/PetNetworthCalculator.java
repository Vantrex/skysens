/*
 * Ported from SkyHelper-Networth calculators/PetNetworthCalculator.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator;

/**
 * Values one pet: level-interpolated base price plus held item, soulbound skin, drone mods and the candy reduction.
 * The non-cosmetic run keeps pets (valued without their skin), as SkyHelper.
 */
public final class PetNetworthCalculator {

    /** Runs the base price and the pet handlers on {@code pet}; {@code price + basePrice} is the value. */
    public static Pet calculate(Pet pet, Prices prices, boolean nonCosmetic) {
        pet.nonCosmetic = nonCosmetic;
        pet.getBasePrice(prices);
        pet.price = 0;
        pet.calculation.clear();

        for (PetHandler handler : Handlers.PET_HANDLERS) {
            if (handler.applies(pet)) {
                handler.calculate(pet, prices);
            }
        }
        return pet;
    }

    private PetNetworthCalculator() {
    }
}
