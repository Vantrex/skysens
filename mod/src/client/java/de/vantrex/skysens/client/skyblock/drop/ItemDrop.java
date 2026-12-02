package de.vantrex.skysens.client.skyblock.drop;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One drop as {@code DropService} reports it: every physical drop is in exactly one {@link ItemDrop}.
 *
 * @param id        Hypixel item id, see {@link DropItemIds}
 * @param name      the item name as Hypixel shows it, without count ("Enchanted Hard Stone", "Lavatears Rune I")
 * @param amount    how many
 * @param coins     value at drop time (price x amount), null if the price is unknown
 * @param signal    which message reported it
 * @param tier      the rare drop tier, null unless {@code signal} is {@link DropSignal#RARE_DROP}
 * @param magicFind the Magic Find of the chat message, null if it had none
 */
public record ItemDrop(@NotNull String id, @NotNull String name, int amount, @Nullable Double coins,
                       @NotNull DropSignal signal, @Nullable DropTierEnum tier, @Nullable String magicFind) {
}
