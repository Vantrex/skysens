package de.vantrex.skysens.backend.networth.domain;

import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.NetworthItemOps;
import java.util.Map;

/**
 * One {@code networth.item} event, parsed and checked in Java before any SQL runs (see
 * {@code docs/architecture/networth.md}). Every value fits its {@code networth_item} column.
 *
 * @param op          the change
 * @param identity    item identity ({@code u:...} or {@code s:...})
 * @param reading     seq of the reading the event belongs to
 * @param itemId      Hypixel id ({@code key}), or {@code null}
 * @param name        display name, or {@code null}
 * @param container   container key, or {@code null}
 * @param count       stack size ({@code amount})
 * @param valueBo     buy order value ({@code coins})
 * @param valueIb     insta buy value ({@code ib}, else {@code valueBo})
 * @param ncBo        non-cosmetic buy order value ({@code nc}, else {@code valueBo})
 * @param ncIb        non-cosmetic insta buy value ({@code ncib}, else {@code valueIb})
 * @param soulboundBo soulbound portion of a tradeable item, buy order ({@code sbv}, else 0)
 * @param soulboundIb soulbound portion, insta buy ({@code sbib}, else 0)
 * @param soulbound   the whole item is soulbound
 * @param cosmetic    cosmetic item
 * @param unpriced    no price found
 * @param level       pet level, or {@code null}
 */
public record ItemChange(Op op, String identity, long reading, String itemId, String name, String container,
        long count, double valueBo, double valueIb, double ncBo, double ncIb, double soulboundBo, double soulboundIb,
        boolean soulbound, boolean cosmetic, boolean unpriced, Integer level) {

    /** Width of {@code networth_item.container}. */
    static final int MAX_CONTAINER_LENGTH = 64;

    /** The {@code op} attribute. */
    public enum Op {
        ADD,
        UPDATE,
        REMOVE
    }

    /**
     * Parses the item event's envelope values and attributes.
     *
     * @throws IllegalArgumentException if a required value is missing or a value is malformed
     */
    public static ItemChange parse(String key, Double amount, Double coins, Map<String, String> attributes) {
        Map<String, String> attrs = attributes == null ? Map.of() : attributes;
        Op op = op(attrs.get(AttributeKeys.NW_OP));
        String identity = attrs.get(AttributeKeys.NW_UID);
        if (identity == null || identity.isBlank() || identity.length() > EventLimits.MAX_NETWORTH_IDENTITY_LENGTH) {
            throw new IllegalArgumentException("uid is missing or longer than "
                    + EventLimits.MAX_NETWORTH_IDENTITY_LENGTH);
        }
        long reading = Attributes.requireLong(attrs, AttributeKeys.NW_READING);
        String container = attrs.get(AttributeKeys.NW_CONTAINER);
        if (container != null && container.length() > MAX_CONTAINER_LENGTH) {
            throw new IllegalArgumentException("container is longer than " + MAX_CONTAINER_LENGTH);
        }
        double valueBo = Attributes.finite(coins, 0);
        double valueIb = Attributes.doubleOr(attrs, AttributeKeys.NW_INSTA_BUY, valueBo);
        double ncBo = Attributes.doubleOr(attrs, AttributeKeys.NW_NON_COSMETIC, valueBo);
        double ncIb = Attributes.doubleOr(attrs, AttributeKeys.NW_NON_COSMETIC_INSTA_BUY, valueIb);
        String level = attrs.get(AttributeKeys.NW_LEVEL);
        return new ItemChange(op, identity, reading, key, attrs.get(AttributeKeys.NW_NAME), container,
                Math.round(Attributes.finite(amount, 0)), valueBo, valueIb, ncBo, ncIb,
                Attributes.doubleOr(attrs, AttributeKeys.NW_SOULBOUND_VALUE, 0),
                Attributes.doubleOr(attrs, AttributeKeys.NW_SOULBOUND_INSTA_BUY, 0),
                Attributes.flag(attrs, AttributeKeys.NW_SOULBOUND), Attributes.flag(attrs, AttributeKeys.NW_COSMETIC),
                Attributes.flag(attrs, AttributeKeys.UNPRICED),
                level == null ? null : Math.toIntExact(Attributes.requireLong(attrs, AttributeKeys.NW_LEVEL)));
    }

    private static Op op(String value) {
        if (value != null) {
            switch (value) {
                case NetworthItemOps.ADD -> {
                    return Op.ADD;
                }
                case NetworthItemOps.UPDATE -> {
                    return Op.UPDATE;
                }
                case NetworthItemOps.REMOVE -> {
                    return Op.REMOVE;
                }
                default -> {
                }
            }
        }
        throw new IllegalArgumentException("op must be ADD, UPDATE or REMOVE");
    }
}
