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
    /** TODO(networth dump): banker menu lore and the tab list's bank line are not known yet. */
    BANK_COOP(NetworthCategories.BANK_COOP, false),
    /** TODO(networth dump): see {@link #BANK_COOP}. */
    BANK_PERSONAL(NetworthCategories.BANK_PERSONAL, false),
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
    /** TODO(networth dump): essence amounts (tab widget or {@code /essence} menu), no exact format known yet. */
    ESSENCE(NetworthCategories.ESSENCE, false),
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
