package de.vantrex.skysens.client.skyblock.gemstone;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Works out how to get the most coins for a gemstone: which quality to craft up to and where to sell it. Pure (no
 * Minecraft). Bazaar prices have the bazaar tax taken off; NPC prices don't.
 *
 * <p>Two views: {@link #perRough} compares the options per Rough gemstone (in theory), {@link #plans} takes the amounts
 * stored in the sack: crafts as many gems of a quality as the stock allows and sells what is left over at its own quality.
 *
 * <p>A bazaar option is hidden when the NPC pays more for the same (product owner's rule): the NPC is the sure thing,
 * a bazaar option that earns less is no reason to wait for or to bother with.
 */
public final class GemstoneSellAdvisor {

    private static final double TIE = 1e-9;

    private GemstoneSellAdvisor() {
    }

    /** Where to sell. */
    public enum Target {
        NPC("NPC"),
        INSTA_SELL("Bazaar insta-sell"),
        SELL_OFFER("Bazaar sell offer");

        private final String displayName;

        Target(String displayName) {
            this.displayName = displayName;
        }

        public @NotNull String displayName() {
            return this.displayName;
        }
    }

    /** Prices by item id, before tax: what the NPC pays, what an instant sell gives, what a sell offer would ask. */
    public interface Prices {
        @NotNull OptionalDouble npc(@NotNull String id);

        @NotNull OptionalDouble instaSell(@NotNull String id);

        @NotNull OptionalDouble sellOffer(@NotNull String id);
    }

    /** The best quality for one target, in coins per Rough gemstone. */
    public record PerRough(@NotNull Target target, @NotNull GemstoneTier tier, double coins) {
    }

    /**
     * What to do with the stored gems for one target: sell {@code sold} (the crafted quality, the leftovers of the
     * lower qualities and any stored higher quality) for {@code coins}. {@code crystals} is the number of crystals a Perfect craft needs.
     */
    public record Plan(@NotNull Target target, @NotNull GemstoneTier tier, @NotNull Map<GemstoneTier, Long> sold,
                       long crystals, double coins) {
    }

    /** Coins for one gem of {@code tier} on {@code target} after tax, empty if it can't be sold there (or is worth nothing). */
    static OptionalDouble net(@NotNull String gem, @NotNull GemstoneTier tier, @NotNull Target target,
                              @NotNull Prices prices, double tax) {
        final String id = tier.itemId(gem);
        final OptionalDouble gross;
        double factor = 1;
        switch (target) {
            case NPC -> gross = tier.npcSellable() ? prices.npc(id) : OptionalDouble.empty();
            case INSTA_SELL -> {
                gross = prices.instaSell(id);
                factor = 1 - tax;
            }
            default -> {
                gross = prices.sellOffer(id);
                factor = 1 - tax;
            }
        }
        return gross.isPresent() && gross.getAsDouble() > 0 ? OptionalDouble.of(gross.getAsDouble() * factor) : OptionalDouble.empty();
    }

    /**
     * The best quality per target, per Rough gemstone, best first; bazaar options below the NPC's are left out. On equal
     * value the lower quality wins (no crafting needed). Empty if nothing is priced.
     */
    public static @NotNull List<PerRough> perRough(@NotNull String gem, @NotNull Prices prices, double tax) {
        final List<PerRough> best = new ArrayList<>();
        for (final Target target : Target.values()) {
            PerRough top = null;
            for (final GemstoneTier tier : GemstoneTier.values()) {
                final OptionalDouble value = tier.needsCrystal() ? OptionalDouble.empty() : net(gem, tier, target, prices, tax);
                if (value.isEmpty()) {
                    continue;
                }
                final double perRough = value.getAsDouble() / tier.roughEquivalent();
                if (top == null || perRough > top.coins() * (1 + TIE)) {
                    top = new PerRough(target, tier, perRough);
                }
            }
            if (top != null) {
                best.add(top);
            }
        }
        final double npc = best.stream().filter(o -> o.target() == Target.NPC).mapToDouble(PerRough::coins).findFirst().orElse(0);
        best.removeIf(o -> o.target() != Target.NPC && o.coins() < npc);
        best.sort(Comparator.comparingDouble(PerRough::coins).reversed());
        return best;
    }

    /**
     * Perfect gems are not ranked: the crystal of the forge recipe has no price, so there is no total. This is the best
     * bazaar value of one Perfect per Rough gemstone <em>before</em> the crystal, empty if it isn't priced.
     */
    public static @NotNull Optional<PerRough> perfectBeforeCrystal(@NotNull String gem, @NotNull Prices prices, double tax) {
        PerRough top = null;
        for (final Target target : new Target[]{Target.INSTA_SELL, Target.SELL_OFFER}) {
            final OptionalDouble value = net(gem, GemstoneTier.PERFECT, target, prices, tax);
            if (value.isPresent() && (top == null || value.getAsDouble() / GemstoneTier.PERFECT.roughEquivalent() > top.coins())) {
                top = new PerRough(target, GemstoneTier.PERFECT, value.getAsDouble() / GemstoneTier.PERFECT.roughEquivalent());
            }
        }
        return Optional.ofNullable(top);
    }

    /**
     * The best plan per target for the stored amounts, best first; bazaar plans below the NPC's are left out. Empty if the
     * sack holds nothing or nothing is priced.
     */
    public static @NotNull List<Plan> plans(@NotNull GemstoneSackLore.Stock stock, @NotNull Prices prices, double tax) {
        final List<Plan> best = new ArrayList<>();
        if (stock.isEmpty()) {
            return best;
        }
        for (final Target target : Target.values()) {
            Plan top = null;
            for (final GemstoneTier goal : GemstoneTier.values()) {
                if (goal.needsCrystal()) {
                    continue; // the crystal has no price: never ranked
                }
                final Plan plan = plan(stock, goal, target, prices, tax);
                if (plan != null && (top == null || plan.coins() > top.coins() * (1 + TIE))) {
                    top = plan;
                }
            }
            if (top != null) {
                best.add(top);
            }
        }
        final double npc = best.stream().filter(p -> p.target() == Target.NPC).mapToDouble(Plan::coins).findFirst().orElse(0);
        best.removeIf(p -> p.target() != Target.NPC && p.coins() < npc);
        best.sort(Comparator.comparingDouble(Plan::coins).reversed());
        return best;
    }

    /** Crafts up to {@code goal} as far as the stock allows and sells everything on {@code target}; null if that isn't possible. */
    static Plan plan(GemstoneSackLore.Stock stock, GemstoneTier goal, Target target, Prices prices, double tax) {
        final long[] have = new long[GemstoneTier.values().length];
        for (final GemstoneTier tier : GemstoneTier.values()) {
            have[tier.ordinal()] = stock.of(tier);
        }
        long crafted = 0;
        for (int i = 1; i <= goal.ordinal(); i++) {
            final int inputs = GemstoneTier.values()[i].inputs();
            crafted = have[i - 1] / inputs;
            have[i] += crafted;
            have[i - 1] -= crafted * inputs;
        }
        if (goal != GemstoneTier.ROUGH && crafted == 0) {
            return null; // nothing made: the same as a lower goal
        }
        final Map<GemstoneTier, Long> sold = new EnumMap<>(GemstoneTier.class);
        double coins = 0;
        for (int i = GemstoneTier.values().length - 1; i >= 0; i--) {
            if (have[i] == 0) {
                continue;
            }
            final GemstoneTier tier = GemstoneTier.values()[i];
            final OptionalDouble value = net(stock.gem(), tier, target, prices, tax);
            if (value.isEmpty()) {
                if (i == goal.ordinal()) {
                    return null; // the crafted quality can't be sold there
                }
                continue; // a quality nobody pays for here stays in the sack
            }
            sold.put(tier, have[i]);
            coins += value.getAsDouble() * have[i];
        }
        return sold.isEmpty() ? null : new Plan(target, goal, sold, goal.needsCrystal() ? crafted : 0, coins);
    }

}
