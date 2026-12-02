package de.vantrex.skysens.client.features.mining.loot;

import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.skyblock.reward.RewardBlock;
import de.vantrex.skysens.client.skyblock.reward.RewardLine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * The value of a mining reward block (T028): rewards at market price minus what the block cost. Pure; prices come in
 * through {@link Prices}.
 * <ul>
 *     <li>Items by name, essence by its bazaar id ({@code ESSENCE_DIAMOND}); powder has no coin value (it is listed in
 *     {@code powder}, the {@code powder.gain} events come from the Powders widget only).</li>
 *     <li>Corpse: the key (SkyHanni's {@code CorpseType}: Lapis free, Tungsten {@code TUNGSTEN_KEY}, Umber
 *     {@code UMBER_KEY}, Vanguard {@code SKELETON_KEY}), none if the Resourceful perk saved it.</li>
 *     <li>Crystal Nucleus: a Jungle Key plus the Sapphire Crystal, which is either a Precursor Apparatus or the six robot
 *     parts given to Professor Robot (SkyHanni's {@code CrystalNucleusApi}); the cheaper of the two counts, since a player
 *     would buy that one. SkyHanni charges the same per run (its option picks one of the two).</li>
 *     <li>Crystal Hollows treasure chests cost nothing.</li>
 * </ul>
 * Keys and parts are always priced at their market price, also when the player farmed them. A cost item without a
 * price makes {@code costKnown} false (it counts as 0).
 */
public record MiningLootValue(@NotNull String key, @NotNull String activity, double revenue, double cost,
                              boolean costKnown, int unpriced, @Nullable String essence, double essenceValue,
                              @Nullable String powder) {

    /** Price lookups: an item by display name (times amount) and one item by Hypixel id. */
    public interface Prices {
        @NotNull OptionalDouble item(@NotNull String name, int amount);

        @NotNull OptionalDouble id(@NotNull String id);
    }

    static final Map<String, String> CORPSE_KEYS = Map.of(
            "TUNGSTEN", "TUNGSTEN_KEY",
            "UMBER", "UMBER_KEY",
            "VANGUARD", "SKELETON_KEY");
    static final String JUNGLE_KEY = "JUNGLE_KEY";
    static final String PRECURSOR_APPARATUS = "PRECURSOR_APPARATUS";
    static final List<String> ROBOT_PARTS = List.of("CONTROL_SWITCH", "ELECTRON_TRANSMITTER", "FTX_3070",
            "ROBOTRON_REFLECTOR", "SUPERLITE_MOTOR", "SYNTHETIC_HEART");

    /** The value of a mining block; null for a block that is no mining loot (a visitor's offer). */
    public static @Nullable MiningLootValue of(@NotNull RewardBlock block, boolean keySaved, @NotNull Prices prices) {
        final String key;
        final String activity;
        switch (block.kind()) {
            case CHEST_LOCKPICKED -> {
                key = "CHEST_LOCKPICKED";
                activity = ProfitService.MINING;
            }
            case CRYSTAL_NUCLEUS -> {
                key = "CRYSTAL_NUCLEUS";
                activity = ProfitService.CRYSTAL_NUCLEUS;
            }
            case CORPSE -> {
                key = block.detail() + "_CORPSE";
                activity = ProfitService.CORPSES;
            }
            default -> {
                return null;
            }
        }
        double revenue = 0;
        int unpriced = 0;
        double essenceValue = 0;
        final StringBuilder essence = new StringBuilder();
        final StringBuilder powder = new StringBuilder();
        for (final RewardLine reward : block.rewards()) {
            switch (reward) {
                case RewardLine.Item item -> {
                    final OptionalDouble value = prices.item(item.name(), item.amount());
                    if (value.isPresent()) {
                        revenue += value.getAsDouble();
                    } else {
                        unpriced++;
                    }
                }
                case RewardLine.Essence e -> {
                    final OptionalDouble price = prices.id(e.priceId());
                    if (price.isPresent()) {
                        essenceValue += price.getAsDouble() * e.amount();
                    } else {
                        unpriced++;
                    }
                    essence.append(essence.isEmpty() ? "" : ",").append(e.type()).append(':').append(e.amount());
                }
                case RewardLine.Powder p -> powder.append(powder.isEmpty() ? "" : ",").append(p.type()).append(':').append(p.amount());
                default -> {
                }
            }
        }
        revenue += essenceValue;
        double cost = 0;
        boolean costKnown = true;
        if (block.kind() == RewardBlock.Kind.CORPSE && !keySaved && !"LAPIS".equals(block.detail())) {
            final String keyId = CORPSE_KEYS.get(block.detail());
            final OptionalDouble price = keyId == null ? OptionalDouble.empty() : prices.id(keyId);
            if (price.isPresent()) {
                cost = price.getAsDouble();
            } else {
                costKnown = false;
            }
        } else if (block.kind() == RewardBlock.Kind.CRYSTAL_NUCLEUS) {
            final OptionalDouble jungleKey = prices.id(JUNGLE_KEY);
            final OptionalDouble sapphire = sapphireCrystalCost(prices);
            cost = jungleKey.orElse(0) + sapphire.orElse(0);
            costKnown = jungleKey.isPresent() && sapphire.isPresent();
        }
        return new MiningLootValue(key, activity, revenue, cost, costKnown, unpriced,
                essence.isEmpty() ? null : essence.toString(), essenceValue,
                powder.isEmpty() ? null : powder.toString());
    }

    /** The cheaper of a Precursor Apparatus and the six robot parts (only if all six are priced); empty if neither is. */
    static @NotNull OptionalDouble sapphireCrystalCost(@NotNull Prices prices) {
        final OptionalDouble apparatus = prices.id(PRECURSOR_APPARATUS);
        double parts = 0;
        boolean partsKnown = true;
        for (final String part : ROBOT_PARTS) {
            final OptionalDouble price = prices.id(part);
            if (price.isEmpty()) {
                partsKnown = false;
                break;
            }
            parts += price.getAsDouble();
        }
        if (apparatus.isPresent() && partsKnown) {
            return OptionalDouble.of(Math.min(apparatus.getAsDouble(), parts));
        }
        return apparatus.isPresent() ? apparatus : partsKnown ? OptionalDouble.of(parts) : OptionalDouble.empty();
    }

    public double profit() {
        return this.revenue - this.cost;
    }

}
