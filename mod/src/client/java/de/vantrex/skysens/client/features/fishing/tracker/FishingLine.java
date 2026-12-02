package de.vantrex.skysens.client.features.fishing.tracker;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/** What a fishing chat line means, parsed by {@link FishingLineParser}. Treasure items are the drop pipeline's, not here. */
public sealed interface FishingLine {

    /** A sea creature bit. {@code doubleHook}: the line had the "DOUBLE HOOK!" prefix, two creatures came. */
    record SeaCreature(@NotNull String name, boolean doubleHook) implements FishingLine {
    }

    /** A "DOUBLE HOOK! ..." line whose text isn't in {@link SeaCreatureMessages}: a creature we don't know yet. */
    record UnknownDoubleHook(@NotNull String text) implements FishingLine {
    }

    /** "TROPHY FISH! You caught Blobfish SILVER!": {@code tier} is BRONZE, SILVER, GOLD or DIAMOND. */
    record TrophyFish(@NotNull String name, @NotNull String tier) implements FishingLine {
    }

    /** "You filleted 3 Trophy Fish and received Silver Magmafish x5 and Magmafish x316!" */
    record Fillet(int fish, @NotNull List<Yield> yields) implements FishingLine {
    }

    /** One item of a fillet: "Magmafish x316". */
    record Yield(@NotNull String name, int amount) {
    }

    /** "GOOD CATCH! You caught a 44,757 Coins!": {@code rank} is GOOD, GREAT or OUTSTANDING. */
    record CoinsTreasure(@NotNull String rank, long coins) implements FishingLine {
    }

}
