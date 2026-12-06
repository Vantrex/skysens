/*
 * Ported from SkyHelper-Networth calculators/handlers/PetCandy.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator.handlers;

import de.vantrex.skysens.shared.networth.calculator.Pet;
import de.vantrex.skysens.shared.networth.calculator.PetHandler;
import de.vantrex.skysens.shared.networth.calculator.Prices;
import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.constants.PetConstants;
import de.vantrex.skysens.shared.networth.model.Calculation;
import de.vantrex.skysens.shared.networth.util.Js;

/** Pets fed with candy are worth less (capped). Must run last: it reads the base price. */
public final class PetCandyHandler implements PetHandler {

    @Override
    public boolean applies(Pet pet) {
        double candyUsed = Js.numOrZero(pet.data("candyUsed"));
        double maxPetCandyXp = candyUsed * 1_000_000;
        double xpLessPetCandy = Js.numOrZero(pet.data("exp")) - maxPetCandyXp;
        return candyUsed > 0 && !PetConstants.BLOCKED_CANDY_REDUCE_PETS.contains(pet.type)
                && xpLessPetCandy < pet.level.xpMax();
    }

    @Override
    public void calculate(Pet pet, Prices prices) {
        double reduceValue = pet.basePrice * (1 - ApplicationWorth.PET_CANDY);
        double maxReduction = pet.level.level() == 100 ? 5_000_000 : 2_500_000;
        reduceValue = Math.min(reduceValue, maxReduction);
        pet.add(new Calculation("CANDY", "PET_CANDY", -reduceValue, Js.numOrZero(pet.data("candyUsed"))));
    }
}
