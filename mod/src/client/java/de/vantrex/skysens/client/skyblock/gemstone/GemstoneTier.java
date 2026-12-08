package de.vantrex.skysens.client.skyblock.gemstone;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * The gemstone qualities and how they are crafted from each other. Source of the recipes: the NotEnoughUpdates item repo,
 * {@code items/<TIER>_<GEM>_GEM.json}, checked for all twelve gemstones: Flawed, Fine and Flawless are a crafting table
 * recipe of 5 stacks of 16 of the quality below (80), Perfect is a forge recipe of 5 Flawless plus 1 {@code <GEM>_CRYSTAL}
 * (72000 s). NPC sell prices come from Hypixel's item list ({@code npc_sell_price}); Perfect has none.
 */
public enum GemstoneTier {

    ROUGH("Rough", 1, 0),
    FLAWED("Flawed", 80, 80),
    FINE("Fine", 80 * 80, 80),
    FLAWLESS("Flawless", 80 * 80 * 80, 80),
    PERFECT("Perfect", 5L * 80 * 80 * 80, 5);

    private final String displayName;
    private final long roughEquivalent;
    private final int inputs;

    GemstoneTier(String displayName, long roughEquivalent, int inputs) {
        this.displayName = displayName;
        this.roughEquivalent = roughEquivalent;
        this.inputs = inputs;
    }

    public @NotNull String displayName() {
        return this.displayName;
    }

    /** How many Rough gemstones one gem of this quality is made from. */
    public long roughEquivalent() {
        return this.roughEquivalent;
    }

    /** How many gems of the quality below one craft needs; 0 for Rough. */
    public int inputs() {
        return this.inputs;
    }

    /** NPCs buy every quality except Perfect. */
    public boolean npcSellable() {
        return this != PERFECT;
    }

    /** Whether the craft needs a gemstone crystal besides the lower quality gems. */
    public boolean needsCrystal() {
        return this == PERFECT;
    }

    /** The item id of this quality of {@code gem} ("RUBY"): {@code FLAWED_RUBY_GEM}. */
    public @NotNull String itemId(@NotNull String gem) {
        return this.name() + "_" + gem.toUpperCase(Locale.ROOT) + "_GEM";
    }

    public @NotNull GemstoneTier below() {
        return values()[this.ordinal() - 1];
    }

}
