package de.vantrex.skysens.client.skyblock.networth;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the snapshot store keeps of one item. Field names are persisted (store files).
 *
 * @param slot          the menu or inventory slot it was read from (-1 if it has none, e.g. derived sack entries)
 * @param itemId        the Hypixel id ({@code ExtraAttributes.id}), {@code PET} for pets
 * @param name          the display name without formatting
 * @param count         stack size, or the stored amount for sack entries
 * @param data          the item's custom data as SNBT ("" if none); the valuation reads enchants, pet info etc. here
 * @param uuid          the SkyBlock uuid ({@code ExtraAttributes.uuid} or {@code petInfo.uuid}), null for stackables.
 *                      Kept only on this PC: never uploaded as is
 * @param soulbound     the lore has a "Soulbound" line (including "Co-op Soulbound")
 * @param coopSoulbound the lore has a "Co-op Soulbound" line
 * @param lastLoreLine  the last non-empty lore line (rarity and type, e.g. "LEGENDARY COSMETIC"), "" if none
 */
public record ItemSnapshot(int slot, @NotNull String itemId, @NotNull String name, long count, @NotNull String data,
                           @Nullable String uuid, boolean soulbound, boolean coopSoulbound, @NotNull String lastLoreLine) {

    /** A copy with another count (sack chat deltas). */
    public ItemSnapshot withCount(long newCount) {
        return new ItemSnapshot(this.slot, this.itemId, this.name, newCount, this.data, this.uuid, this.soulbound,
                this.coopSoulbound, this.lastLoreLine);
    }
}
