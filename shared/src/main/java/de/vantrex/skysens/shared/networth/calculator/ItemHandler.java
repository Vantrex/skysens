package de.vantrex.skysens.shared.networth.calculator;

/** One SkyHelper item modifier rule ({@code calculators/handlers/*.js}). Stateless. */
public interface ItemHandler {

    /** Whether the rule applies to the item. */
    boolean applies(SkyBlockItem item);

    /** Adds the rule's value to the item ({@code price}, {@code basePrice}, {@code calculation}). */
    void calculate(SkyBlockItem item, Prices prices);

    /** Cosmetic rules are skipped in the non-cosmetic run. */
    default boolean isCosmetic() {
        return false;
    }
}
