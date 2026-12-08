package de.vantrex.skysens.shared.bi.api;

/**
 * One pet of a member in {@link NetworthApiMemberDto}, valued like the tracker values pets.
 *
 * @param type      pet type ({@code BEE})
 * @param name      the engine's display name, or {@code null}
 * @param tier      rarity ({@code LEGENDARY})
 * @param level     pet level, or {@code null}
 * @param heldItem  held item id, or {@code null}
 * @param skin      skin id, or {@code null}
 * @param active    whether it is the active pet
 * @param soulbound whether the whole pet counts as soulbound
 * @param unpriced  whether no price was found (valued 0)
 * @param valueBo   value, buy order prices
 * @param valueIb   value, insta buy prices
 * @param ncBo      value of the non-cosmetic run (skin left out), buy order
 * @param ncIb      the same, insta buy
 */
public record NetworthApiPetDto(String type, String name, String tier, Integer level, String heldItem, String skin,
        boolean active, boolean soulbound, boolean unpriced, double valueBo, double valueIb, double ncBo,
        double ncIb) {
}
