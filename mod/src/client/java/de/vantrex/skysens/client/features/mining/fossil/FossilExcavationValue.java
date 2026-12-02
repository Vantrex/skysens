package de.vantrex.skysens.client.features.mining.fossil;

import de.vantrex.skysens.client.skyblock.reward.RewardBlock;
import de.vantrex.skysens.client.skyblock.reward.RewardLine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The value of one Fossil Excavator run (T037), as SkyHanni's tracker values it: the loot at market price, Fossil Dust
 * as a 500th of a Suspicious Scrap each (a scrap costs 500 dust), minus one Suspicious Scrap per excavation (also an
 * empty one). The chisel is not consumed and not costed. Glacite Powder is listed only; {@code powder.gain} comes from
 * the Powders widget. A scrap without a price makes {@code costKnown} false (cost 0). Pure; prices come in through
 * {@link Prices}.
 *
 * @param revenue  loot value including essence and Fossil Dust
 * @param cost     the Suspicious Scrap
 * @param dust     Fossil Dust gained
 * @param unpriced loot lines without a price (valued 0)
 * @param powder   the Glacite Powder of the block, {@code GLACITE:3000}, or null
 * @param loot     {@code Name:amount} pairs, comma-separated, at most {@link #MAX_LOOT_LENGTH} characters
 * @param empty    the "You didn't find anything" result
 */
public record FossilExcavationValue(double revenue, double cost, boolean costKnown, long dust, int unpriced,
                                    @Nullable String powder, @NotNull String loot, boolean empty) {

    /** Price lookups: an item by display name (times amount) and one item by Hypixel id. */
    public interface Prices {
        @NotNull OptionalDouble item(@NotNull String name, int amount);

        @NotNull OptionalDouble id(@NotNull String id);
    }

    /** The scrap every excavation uses (price id). */
    static final String SCRAP = "SUSPICIOUS_SCRAP";
    /** What a Suspicious Scrap costs in Fossil Dust. */
    static final double DUST_PER_SCRAP = 500;
    /** The BI attribute value limit (shared {@code EventLimits.MAX_ATTRIBUTE_VALUE_LENGTH}). */
    static final int MAX_LOOT_LENGTH = 256;
    /** "20 Fossil Dust" or "+20 Fossil Dust", in case the line isn't "Fossil Dust x20". */
    private static final Pattern DUST_FIRST = Pattern.compile("^\\+?([\\d,]+) Fossil Dust$");

    /** An excavation that found nothing: the scrap is lost. */
    public static @NotNull FossilExcavationValue nothing(@NotNull FossilExcavationValue.Prices prices) {
        return of(List.of(), true, prices);
    }

    /** The value of an "EXCAVATION COMPLETE" block. */
    public static @NotNull FossilExcavationValue of(@NotNull RewardBlock block, @NotNull FossilExcavationValue.Prices prices) {
        return of(block.rewards(), false, prices);
    }

    static @NotNull FossilExcavationValue of(@NotNull List<RewardLine> rewards, boolean empty,
                                             @NotNull FossilExcavationValue.Prices prices) {
        final OptionalDouble scrap = prices.id(SCRAP);
        double revenue = 0;
        long dust = 0;
        int unpriced = 0;
        final StringBuilder loot = new StringBuilder();
        final StringBuilder powder = new StringBuilder();
        for (final RewardLine reward : rewards) {
            switch (reward) {
                case RewardLine.Item item when "Fossil Dust".equals(item.name()) -> {
                    dust += item.amount();
                    addLoot(loot, "Fossil Dust", item.amount());
                }
                case RewardLine.Item item -> {
                    final OptionalDouble value = prices.item(item.name(), item.amount());
                    if (value.isPresent()) {
                        revenue += value.getAsDouble();
                    } else {
                        unpriced++;
                    }
                    addLoot(loot, item.name(), item.amount());
                }
                case RewardLine.Essence e -> {
                    final OptionalDouble price = prices.id(e.priceId());
                    if (price.isPresent()) {
                        revenue += price.getAsDouble() * e.amount();
                    } else {
                        unpriced++;
                    }
                    addLoot(loot, e.type() + " Essence", e.amount());
                }
                case RewardLine.Powder p -> {
                    powder.append(powder.isEmpty() ? "" : ",").append(p.type()).append(':').append(p.amount());
                    addLoot(loot, p.type() + " Powder", p.amount());
                }
                case RewardLine.Other other -> {
                    final Matcher m = DUST_FIRST.matcher(other.text());
                    if (m.matches()) {
                        final long amount = RewardLine.number(m.group(1));
                        dust += amount;
                        addLoot(loot, "Fossil Dust", amount);
                    }
                }
                default -> {
                }
            }
        }
        if (dust > 0 && scrap.isPresent()) {
            revenue += scrap.getAsDouble() / DUST_PER_SCRAP * dust;
        }
        String lootText = loot.toString();
        if (lootText.length() > MAX_LOOT_LENGTH) {
            lootText = lootText.substring(0, MAX_LOOT_LENGTH);
        }
        return new FossilExcavationValue(revenue, scrap.orElse(0), scrap.isPresent(), dust, unpriced,
                powder.isEmpty() ? null : powder.toString(), lootText, empty);
    }

    private static void addLoot(StringBuilder loot, String name, long amount) {
        loot.append(loot.isEmpty() ? "" : ",").append(name).append(':').append(amount);
    }

    public double profit() {
        return this.revenue - this.cost;
    }

}
