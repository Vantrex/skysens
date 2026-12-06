package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * One entry of {@code gemstone_slots} in Hypixel's items resource.
 *
 * @param slotType {@code slot_type} ({@code COMBAT}, {@code SAPPHIRE}, ...)
 * @param costs    unlock {@code costs}, or {@code null} if the slot is unlocked from the start
 */
public record NetworthGemstoneSlot(String slotType, List<NetworthItemCost> costs) {
}
