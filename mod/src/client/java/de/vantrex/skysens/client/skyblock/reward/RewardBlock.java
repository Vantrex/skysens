package de.vantrex.skysens.client.skyblock.reward;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * One reward block Hypixel sends as a group of chat lines: a header, "REWARDS" and one indented line per reward
 * (T028). Parsed by {@link RewardBlockParser}; the reward lines by {@link RewardLine#parse(String)}.
 *
 * @param kind   which block
 * @param detail the corpse type ({@code TUNGSTEN}) or the visitor's name, null for the others
 * @param rarity the visitor's rarity ({@code LEGENDARY}), null for the others
 * @param lines  the reward lines, trimmed, in order
 */
public record RewardBlock(@NotNull Kind kind, @Nullable String detail, @Nullable String rarity, @NotNull List<String> lines) {

    /** The blocks the trackers read. */
    public enum Kind {
        /** "  CHEST LOCKPICKED ": a Crystal Hollows treasure chest. */
        CHEST_LOCKPICKED,
        /** "  CRYSTAL NUCLEUS LOOT BUNDLE ": the reward of placing the five crystals. */
        CRYSTAL_NUCLEUS,
        /** "  TUNGSTEN CORPSE LOOT! ": a Glacite Mineshaft corpse; {@code detail} is the corpse type. */
        CORPSE,
        /** "OFFER ACCEPTED with Carpenter (RARE)": a Garden visitor's offer; {@code detail} is the visitor. */
        VISITOR,
        /** "  EXCAVATION COMPLETE": the loot of one Fossil Excavator run (T037, format from SkyHanni, not captured). */
        EXCAVATION
    }

    /** The reward lines parsed. */
    public @NotNull List<RewardLine> rewards() {
        return this.lines.stream().map(RewardLine::parse).toList();
    }

}
