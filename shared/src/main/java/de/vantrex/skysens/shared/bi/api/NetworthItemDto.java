package de.vantrex.skysens.shared.bi.api;

/**
 * One item of the current item set.
 *
 * @param identity    item identity ({@code u:...} or {@code s:...}), never a raw item uuid
 * @param itemId      Hypixel id (pets {@code TYPE;rarity})
 * @param name        stripped display name
 * @param container   container key
 * @param count       stack size
 * @param valueBo     buy order value
 * @param valueIb     insta buy value
 * @param ncBo        non-cosmetic buy order value
 * @param ncIb        non-cosmetic insta buy value
 * @param soulboundBo soulbound portion, buy order
 * @param soulboundIb soulbound portion, insta buy
 * @param soulbound   the whole item is soulbound
 * @param cosmetic    cosmetic item
 * @param unpriced    no price found (valued 0)
 * @param level       pet level, or {@code null}
 * @param owner       UUID of the owner, only with {@code member=ALL}, else {@code null}
 */
public record NetworthItemDto(String identity, String itemId, String name, String container, Long count,
        Double valueBo, Double valueIb, Double ncBo, Double ncIb, Double soulboundBo, Double soulboundIb,
        Boolean soulbound, Boolean cosmetic, Boolean unpriced, Integer level, String owner) {
}
