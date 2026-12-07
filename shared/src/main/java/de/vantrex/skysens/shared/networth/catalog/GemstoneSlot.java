package de.vantrex.skysens.shared.networth.catalog;

import java.util.List;

/**
 * One gemstone slot of an item ({@code gemstone_slots[]} of Hypixel's items resource).
 *
 * @param slotType slot type ({@code COMBAT}, {@code SAPPHIRE}, ...)
 * @param costs    unlock costs, {@code null} if the slot is unlocked from the start
 */
public record GemstoneSlot(String slotType, List<ItemCost> costs) {
}
