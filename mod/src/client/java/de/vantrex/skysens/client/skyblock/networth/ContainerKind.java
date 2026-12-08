package de.vantrex.skysens.client.skyblock.networth;

import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import org.jetbrains.annotations.NotNull;

/**
 * The kinds of containers the networth readers know. The enum names are persisted (snapshot store files), never
 * rename one. {@link #isActive()} is false for containers whose menu or data format is not known yet: their plumbing
 * exists, but nothing reads them until in-game dumps settle the format (see {@code docs/architecture/networth.md}).
 */
public enum ContainerKind {

    PURSE(NetworthCategories.PURSE, true),
    /** From the tab list's {@code Bank:} line (rounded, {@link BankTabLine}). TODO(networth dump): the exact banker menu. */
    BANK_COOP(NetworthCategories.BANK_COOP, true),
    /** See {@link #BANK_COOP}: the second balance of the {@code Bank:} line, co-op profiles only. */
    BANK_PERSONAL(NetworthCategories.BANK_PERSONAL, true),
    INVENTORY(NetworthCategories.INVENTORY, true),
    ARMOR(NetworthCategories.ARMOR, true),
    EQUIPMENT(NetworthCategories.EQUIPMENT, true),
    WARDROBE(NetworthCategories.WARDROBE, true),
    /** The equipment wardrobe ({@code (n/m) Equipment Sets}); counts as equipment, the worn set is deduped by uuid. */
    EQUIPMENT_WARDROBE(NetworthCategories.EQUIPMENT, true),
    ENDER_CHEST(NetworthCategories.ENDER_CHEST, true),
    BACKPACK(NetworthCategories.BACKPACKS, true),
    PETS(NetworthCategories.PETS, true),
    ACCESSORY_BAG(NetworthCategories.ACCESSORIES, true),
    SACK(NetworthCategories.SACKS, true),
    /** TODO(networth dump): the Runes Sack's lore and the Sack of Sacks (no per-sack counts in its overview). */
    SACK_UNKNOWN(NetworthCategories.SACKS, false),
    MUSEUM(NetworthCategories.MUSEUM, true),
    /**
     * From the tab list's Essence widget when the player shows it ({@link NetworthEssence}). TODO(networth dump): the
     * essence menu, for players without the widget.
     */
    ESSENCE(NetworthCategories.ESSENCE, true),
    PERSONAL_VAULT(NetworthCategories.PERSONAL_VAULT, true),
    QUIVER(NetworthCategories.QUIVER, true),
    /** TODO(networth dump): menu title, paging and slots unknown. */
    FISHING_BAG(NetworthCategories.FISHING_BAG, false),
    /** TODO(networth dump): menu title, paging and slots unknown. */
    POTION_BAG(NetworthCategories.POTION_BAG, false);

    private final String category;
    private final boolean active;

    ContainerKind(@NotNull String category, boolean active) {
        this.category = category;
        this.active = active;
    }

    /** The {@link NetworthCategories} value this container counts towards. */
    public @NotNull String category() {
        return this.category;
    }

    /** Whether the readers read this kind; false while its format is unknown. */
    public boolean isActive() {
        return this.active;
    }
}
