/*
 * Ported from SkyHelper-Networth calculators/handlers/DroneMods.js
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

import java.util.Map;

/** Adds the mods installed in a Precursor Drone pet ({@code extra.<name>_mod}). */
public final class DroneModsHandler implements PetHandler {

    @Override
    public boolean applies(Pet pet) {
        Map<String, Object> extra = Js.map(pet.data("extra"));
        return "PRECURSOR_DRONE".equals(pet.type) && extra != null
                && extra.keySet().stream().anyMatch(key -> key.endsWith("_mod"));
    }

    @Override
    public void calculate(Pet pet, Prices prices) {
        for (Map.Entry<String, Object> mod : Js.map(pet.data("extra")).entrySet()) {
            if (mod.getKey().endsWith("_mod") && Js.truthy(mod.getValue())) {
                String itemId = Js.upper(mod.getKey().substring(0, mod.getKey().length() - 4));
                if (prices.has(itemId)) {
                    pet.add(new Calculation(itemId, "DRONE_MOD", prices.get(itemId) * ApplicationWorth.PET_ITEM, 1));
                }
            }
        }
    }
}
