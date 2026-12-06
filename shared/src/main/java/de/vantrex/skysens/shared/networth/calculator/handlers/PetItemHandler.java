/*
 * Ported from SkyHelper-Networth calculators/handlers/PetItem.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.Pet;
import de.vantrex.skysens.shared.networth.calculator.PetHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

/** Adds the pet's held item. */
public final class PetItemHandler implements PetHandler {

    @Override
    public boolean applies(Pet pet) {
        return Js.truthy(pet.data("heldItem"));
    }

    @Override
    public void calculate(Pet pet, Prices prices) {
        String heldItem = Js.str(pet.data("heldItem"));
        pet.add(new Calculation(heldItem, "PET_ITEM", prices.get(heldItem) * ApplicationWorth.PET_ITEM, 1));
    }
}
