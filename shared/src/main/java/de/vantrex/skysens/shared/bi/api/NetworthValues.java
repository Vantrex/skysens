package de.vantrex.skysens.shared.bi.api;

/**
 * The 8 numbers every networth category has: {mode} x {all, non-cosmetic} x {value, soulbound part}. "Leave soulbound
 * out" is value minus soulbound of the same run.
 *
 * @param valueBo  everything, buy order
 * @param valueIb  everything, insta buy
 * @param ncBo     non-cosmetic, buy order
 * @param ncIb     non-cosmetic, insta buy
 * @param sbBo     soulbound part of {@code valueBo}
 * @param sbIb     soulbound part of {@code valueIb}
 * @param ncSbBo   soulbound part of {@code ncBo}
 * @param ncSbIb   soulbound part of {@code ncIb}
 */
public record NetworthValues(double valueBo, double valueIb, double ncBo, double ncIb, double sbBo, double sbIb,
        double ncSbBo, double ncSbIb) {
}
