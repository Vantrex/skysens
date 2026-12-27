package de.vantrex.skysens.client.skyblock.gemstone;

import de.vantrex.skysens.client.util.NumberUtil;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The tooltip lines of the Gemstones Sack sell hint, as legacy formatted text ({@code §} codes). Pure (no Minecraft).
 * Empty when nothing is priced, so the tooltip stays as it was.
 */
public final class GemstoneSellHint {

    private GemstoneSellHint() {
    }

    /**
     * @param taxPercent the bazaar tax in percent, {@code taxKnown} false if it is the base rate because the Community
     *                   Shop hasn't been read yet
     */
    public static @NotNull List<String> lines(@NotNull GemstoneSackLore.Stock stock, @NotNull GemstoneSellAdvisor.Prices prices,
                                              double taxPercent, boolean taxKnown) {
        final double tax = taxPercent / 100;
        final List<GemstoneSellAdvisor.PerRough> perRough = GemstoneSellAdvisor.perRough(stock.gem(), prices, tax);
        final List<GemstoneSellAdvisor.Plan> plans = GemstoneSellAdvisor.plans(stock, prices, tax);
        final List<String> lines = new ArrayList<>();
        if (perRough.isEmpty() && plans.isEmpty()) {
            return lines;
        }
        lines.add("");
        lines.add("§5§lSkySens §7sell hint §8(bazaar tax " + trim(taxPercent) + "%)");
        if (!taxKnown) {
            lines.add("§8Base rate: open the Community Shop to read yours");
        }
        boolean crystalMissing = false;
        if (!perRough.isEmpty()) {
            lines.add("§7Best per Rough gemstone:");
            for (final GemstoneSellAdvisor.PerRough option : perRough) {
                final String quality = option.target() == GemstoneSellAdvisor.Target.NPC && option.tier() == GemstoneTier.ROUGH
                        ? "any quality" : option.tier().displayName();
                lines.add(" §a" + option.target().displayName() + "§7: §f" + quality + (option.crystalMissing() ? "*" : "")
                        + " §8" + perRough(option.coins()) + "/Rough");
                crystalMissing |= option.crystalMissing();
            }
        }
        if (!plans.isEmpty()) {
            lines.add("§7With your stock:");
            for (final GemstoneSellAdvisor.Plan plan : plans) {
                lines.add(" §a" + plan.target().displayName() + "§7: §6" + NumberUtil.formatCoins(plan.coins()) + " coins"
                        + (plan.crystalMissing() ? "*" : ""));
                crystalMissing |= plan.crystalMissing();
                for (final String detail : wrap(describe(plan), WIDTH)) {
                    lines.add("   §8" + detail);
                }
            }
        }
        if (crystalMissing) {
            lines.add("§8* " + title(stock.gem()) + " Crystal has no price: its cost is not included");
        }
        return lines;
    }

    private static final int WIDTH = 44;

    /** Breaks {@code text} at spaces (after commas) into lines of at most {@code width} characters where possible. */
    static List<String> wrap(String text, int width) {
        final List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (final String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                lines.add(line.toString());
                line = new StringBuilder();
            }
            line.append(line.length() == 0 ? "" : " ").append(word);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    static String describe(GemstoneSellAdvisor.Plan plan) {
        final StringBuilder text = new StringBuilder(plan.tier() == GemstoneTier.ROUGH ? "Sell " : "Craft to " + plan.tier().displayName() + ", sell ");
        boolean first = true;
        final GemstoneTier[] tiers = GemstoneTier.values();
        for (int i = tiers.length - 1; i >= 0; i--) {
            final Long amount = plan.sold().get(tiers[i]);
            if (amount == null) {
                continue;
            }
            text.append(first ? "" : ", ").append(NumberUtil.formatCoins(amount)).append(' ').append(tiers[i].displayName());
            first = false;
        }
        if (plan.crystals() > 0) {
            text.append(" (").append(NumberUtil.formatCoins(plan.crystals())).append(" crystals)");
        }
        return text.toString();
    }

    private static String perRough(double coins) {
        return coins >= 100 ? NumberUtil.formatCoins(coins) : String.format(Locale.ROOT, "%.2f", coins);
    }

    private static String trim(double value) {
        return new BigDecimal(Double.toString(value)).stripTrailingZeros().toPlainString();
    }

    private static String title(String gem) {
        return gem.isEmpty() ? gem : gem.charAt(0) + gem.substring(1).toLowerCase(Locale.ROOT);
    }

}
