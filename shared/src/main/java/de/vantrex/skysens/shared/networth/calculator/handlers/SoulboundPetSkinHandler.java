/*
 * Ported from SkyHelper-Networth calculators/handlers/SoulboundPetSkin.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.Pet;
import de.vantrex.skysens.shared.networth.calculator.PetHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;

/** A skin on a soulbound pet adds part of the skin's price (all run only). */
public final class SoulboundPetSkinHandler implements PetHandler {

    @Override
    public boolean applies(Pet pet) {
        return pet.skin != null && pet.isSoulbound() && !pet.nonCosmetic;
    }

    @Override
    public void calculate(Pet pet, Prices prices) {
        String id = "PET_SKIN_" + pet.skin;
        if (!prices.has(id)) {
            return;
        }
        pet.add(new Calculation(pet.skin, "SOULBOUND_PET_SKIN", prices.get(id) * ApplicationWorth.SOULBOUND_PET_SKINS, 1));
    }
}
