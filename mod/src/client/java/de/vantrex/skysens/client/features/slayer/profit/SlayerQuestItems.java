package de.vantrex.skysens.client.features.slayer.profit;

import de.vantrex.skysens.client.features.slayer.rng.SlayerRngDrop;
import de.vantrex.skysens.client.features.slayer.rng.SlayerTypeEnum;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Items only a slayer quest of a type gives: the drops of its RNG meter ({@link SlayerTypeEnum#getDrops()}) and its boss
 * token (Revenant Flesh, Tarantula Web, ...). Used when the player does Diana and a slayer quest at the same time: such
 * an item is slayer loot even though the activity says Diana. Pure, unit tested.
 */
final class SlayerQuestItems {

    /** The token every boss and most minibosses of a slayer drop, by Hypixel item id. */
    private static final Map<SlayerTypeEnum, String> TOKENS = Map.of(
            SlayerTypeEnum.REVENANT, "REVENANT_FLESH",
            SlayerTypeEnum.TARANTULA, "TARANTULA_WEB",
            SlayerTypeEnum.SVEN, "WOLF_TOOTH",
            SlayerTypeEnum.VOIDGLOOM, "NULL_SPHERE",
            SlayerTypeEnum.INFERNO, "DERELICT_ASHES",
            SlayerTypeEnum.RIFTSTALKER, "COVEN_SEAL");

    private SlayerQuestItems() {
    }

    /**
     * Whether an item (Hypixel id and shown name) is slayer-only loot of {@code type}; with an unknown type, of any
     * slayer.
     */
    static boolean isSlayerItem(@Nullable SlayerTypeEnum type, @NotNull String id, @NotNull String name) {
        if (type == null) {
            for (final SlayerTypeEnum any : SlayerTypeEnum.values()) {
                if (isSlayerItem(any, id, name)) {
                    return true;
                }
            }
            return false;
        }
        if (id.equals(TOKENS.get(type))) {
            return true;
        }
        final String wanted = SlayerRngDrop.normalize(name);
        for (final SlayerRngDrop drop : type.getDrops()) {
            if (drop.isNone()) {
                continue;
            }
            if (((Enum<?>) drop).name().equals(id) || SlayerRngDrop.normalize(drop.getItemName()).equals(wanted)) {
                return true;
            }
        }
        return false;
    }

}
