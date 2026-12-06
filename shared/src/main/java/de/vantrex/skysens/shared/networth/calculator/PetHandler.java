package de.vantrex.skysens.shared.networth.calculator;

/** One SkyHelper pet modifier rule (pet item, candy, skins, drone mods). Stateless. */
public interface PetHandler {

    boolean applies(Pet pet);

    void calculate(Pet pet, Prices prices);
}
