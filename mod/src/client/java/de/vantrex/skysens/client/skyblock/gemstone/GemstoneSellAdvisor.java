package de.vantrex.skysens.client.skyblock.gemstone;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.OptionalDouble;

/**
 * Works out how to get the most coins for a gemstone: which quality to craft up to and where to sell it. Pure (no
 * Minecraft). Bazaar prices have the bazaar tax taken off; NPC prices don't.
 *
 * <p>Two views: {@link #perRough} compares the options per Rough gemstone (in theory), {@link #plans} takes the amounts
 * stored in the sack: crafts as many gems of a quality as the stock allows and sells what is left over at its own quality.
 *
 * <p>Only the best options are shown (see {@link #perRough}); a Perfect gem costs a crystal, priced by its lowest BIN.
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

        /** What one {@code <GEM>_CRYSTAL} of {@code gem} ("RUBY") costs to buy (lowest BIN), empty if unknown. */
        @NotNull OptionalDouble crystal(@NotNull String gem);
    }

    /** The best quality for one target, in coins per Rough gemstone. */
    public record PerRough(@NotNull Target target, @NotNull GemstoneTier tier, double coins, boolean crystalMissing) {
        public boolean isPerfect() {
            return this.tier == GemstoneTier.PERFECT;
        }
    }

    /**
     * What to do with the stored gems for one target: sell {@code sold} (the crafted quality, the leftovers of the
     * lower qualities and any stored higher quality) for {@code coins}. {@code crystals} is the number of crystals a Perfect
     * craft needs; their price is already subtracted from {@code coins} unless {@code crystalMissing} (no price known).
     */
    public record Plan(@NotNull Target target, @NotNull GemstoneTier tier, @NotNull Map<GemstoneTier, Long> sold,
                       long crystals, double coins, boolean crystalMissing) {
        public boolean isPerfect() {
            return this.tier == GemstoneTier.PERFECT;
        }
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
     * The options worth showing per Rough gemstone, best first: the best instant one (bazaar insta-sell or NPC, any quality)
     * and the best sell offer, the latter only if it pays more than the instant one. A Perfect gem has the crystal's price
     * taken off; without a price it is still listed, flagged {@code crystalMissing}. If the best option is a Perfect, the
     * best option of a lower quality is added. On equal value the lower quality wins (no crafting needed), and the NPC
     * wins over the bazaar. Empty if nothing is priced.
     */
    public static @NotNull List<PerRough> perRough(@NotNull String gem, @NotNull Prices prices, double tax) {
        final OptionalDouble crystal = prices.crystal(gem);
        final Map<Target, PerRough> all = new EnumMap<>(Target.class);
        final Map<Target, PerRough> lower = new EnumMap<>(Target.class);
        for (final Target target : Target.values()) {
            for (final GemstoneTier tier : GemstoneTier.values()) {
                final OptionalDouble value = net(gem, tier, target, prices, tax);
                if (value.isEmpty()) {
                    continue;
                }
                final double coins = tier.needsCrystal() ? value.getAsDouble() - crystal.orElse(0) : value.getAsDouble();
                if (coins <= 0) {
                    continue;
                }
                final PerRough option = new PerRough(target, tier, coins / tier.roughEquivalent(), tier.needsCrystal() && crystal.isEmpty());
                keepBetter(all, option, PerRough::target, PerRough::coins);
                if (!tier.needsCrystal()) {
                    keepBetter(lower, option, PerRough::target, PerRough::coins);
                }
            }
        }
        return select(all, lower, PerRough::coins, PerRough::isPerfect);
    }

    /**
     * The options worth showing for the stored amounts, best first, by the same rules as {@link #perRough}: best instant
     * plan, best sell-offer plan if it pays more, plus the best plan without a Perfect craft if the best one crafts Perfect.
     * Empty if the sack holds nothing or nothing is priced.
     */
    public static @NotNull List<Plan> plans(@NotNull GemstoneSackLore.Stock stock, @NotNull Prices prices, double tax) {
        if (stock.isEmpty()) {
            return new ArrayList<>();
        }
        final OptionalDouble crystal = prices.crystal(stock.gem());
        final Map<Target, Plan> all = new EnumMap<>(Target.class);
        final Map<Target, Plan> lower = new EnumMap<>(Target.class);
        for (final Target target : Target.values()) {
            for (final GemstoneTier goal : GemstoneTier.values()) {
                final Plan plan = plan(stock, goal, target, prices, tax, crystal);
                if (plan == null || plan.coins() <= 0) {
                    continue;
                }
                keepBetter(all, plan, Plan::target, Plan::coins);
                if (!goal.needsCrystal()) {
                    keepBetter(lower, plan, Plan::target, Plan::coins);
                }
            }
        }
        return select(all, lower, Plan::coins, Plan::isPerfect);
    }

    /** Keeps the better of {@code map}'s entry and {@code candidate}; the earlier (lower) quality wins ties. */
    private static <T> void keepBetter(Map<Target, T> map, T candidate, Function<T, Target> target, ToDoubleFunction<T> coins) {
        final T top = map.get(target.apply(candidate));
        if (top == null || coins.applyAsDouble(candidate) > coins.applyAsDouble(top) * (1 + TIE)) {
            map.put(target.apply(candidate), candidate);
        }
    }

    /** The display rules: best instant (NPC before insta-sell on a tie), best offer if better, lower-quality fallback behind a Perfect. */
    private static <T> List<T> select(Map<Target, T> all, Map<Target, T> lower, ToDoubleFunction<T> coins, Predicate<T> perfect) {
        final List<T> shown = new ArrayList<>();
        final T npc = all.get(Target.NPC);
        final T insta = all.get(Target.INSTA_SELL);
        final T offer = all.get(Target.SELL_OFFER);
        final T instant = npc == null ? insta : insta == null ? npc
                : coins.applyAsDouble(insta) > coins.applyAsDouble(npc) * (1 + TIE) ? insta : npc;
        if (instant != null) {
            shown.add(instant);
        }
        if (offer != null && (instant == null || coins.applyAsDouble(offer) > coins.applyAsDouble(instant) * (1 + TIE))) {
            shown.add(offer);
        }
        shown.sort(Comparator.comparingDouble(coins).reversed());
        if (!shown.isEmpty() && perfect.test(shown.get(0)) && shown.stream().noneMatch(o -> !perfect.test(o))) {
            lower.values().stream().max(Comparator.comparingDouble(coins)).ifPresent(shown::add);
        }
        return shown;
    }

    /** Crafts up to {@code goal} as far as the stock allows and sells everything on {@code target}; null if that isn't possible. */
    static Plan plan(GemstoneSackLore.Stock stock, GemstoneTier goal, Target target, Prices prices, double tax, OptionalDouble crystal) {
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
        if (sold.isEmpty()) {
            return null;
        }
        final long crystals = goal.needsCrystal() ? crafted : 0;
        return new Plan(target, goal, sold, crystals, coins - crystals * crystal.orElse(0), crystals > 0 && crystal.isEmpty());
    }

}
