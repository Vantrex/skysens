package de.vantrex.skysens.client.skyblock.drop;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One drop announced in chat, parsed by {@link ChatDropParser}.
 *
 * @param signal    which kind of message it was
 * @param prefix    how the message starts: "RARE DROP!", "PET DROP!", "COMPACT!", ...
 * @param tier      the rare drop tier, null for pet and Compact drops
 * @param text      the drop as the message shows it after the prefix, Magic Find included:
 *                  "(◆ Lavatears Rune I) (+323% ✯ Magic Find)"
 * @param item      the item as a price lookup and the loot share want it: no Magic Find, ASCII only, outer
 *                  parentheses removed, count kept ("3x Foul Flesh", "Lavatears Rune I")
 * @param magicFind the Magic Find number of "(+323% ✯ Magic Find)", null if the message has none
 * @param id        the Hypixel item id, see {@link DropItemIds}
 * @param amount    how many dropped
 */
public record ChatDrop(@NotNull DropSignal signal, @NotNull String prefix, @Nullable DropTierEnum tier,
                       @NotNull String text, @NotNull String item, @Nullable String magicFind,
                       @NotNull String id, int amount) {

    /** The item without the count, e.g. "Foul Flesh" for "3x Foul Flesh". */
    public @NotNull String name() {
        return DropItemIds.parse(this.item).name();
    }

}
