package de.vantrex.skysens.client.features.slayer.profit;

import de.vantrex.skysens.client.features.slayer.rng.SlayerTypeEnum;
import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The key of a slayer boss in the slayer profit repository and in BI ({@code slayer.boss}): the slayer type's short name
 * and the tier as a number, e.g. "Revenant Horror IV" is {@code REVENANT_4}. A boss without a tier keeps just the
 * short name. Persisted names, don't change how a key is built.
 */
public final class SlayerBossKey {

    private static final Pattern BOSS_WITH_TIER = Pattern.compile("^(.+) ([IVX]+)$");

    private SlayerBossKey() {
    }

    /** The key for a boss line as the sidebar or spawn message shows it, null for null or blank. */
    public static @Nullable String of(@Nullable String boss) {
        if (boss == null || boss.isBlank()) {
            return null;
        }
        final String trimmed = boss.trim();
        final Matcher matcher = BOSS_WITH_TIER.matcher(trimmed);
        final boolean tiered = matcher.matches();
        final String name = tiered ? matcher.group(1) : trimmed;
        final SlayerTypeEnum type = SlayerTypeEnum.byBoss(trimmed);
        final String base = type != null ? type.name() : ItemIdUtil.toId(name);
        return tiered ? base + "_" + ItemIdUtil.romanToInt(matcher.group(2)) : base;
    }

}
