package de.vantrex.skysens.client.skyblock.diana;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Diana chat lines that appeared with the 2026 ritual rework, parsed from colourless raw lines. Pure, unit tested
 * with lines from real game logs (see {@code DianaLineParserTest}).
 * <ul>
 *   <li>{@code CAUGHT! You cocooned a Empyrean Cretan Bull!}: a mythological mob was taken down. Hunting cocoons use
 *       the same line, so only names with a ritual tier prefix or a rare mob name count.</li>
 *   <li>{@code LOOT SHARE You received loot for assisting <name>!} and
 *       {@code LOOT SHARE! You received 2 King Minos Shards for assisting <name>!}: someone else's rare mob kill.</li>
 * </ul>
 */
public final class DianaLineParser {

    /** The tier prefixes of mythological mobs since the rework, "Empyrean Cretan Bull". */
    public static final Set<String> TIER_PREFIXES = Set.of("Empyrean", "Exalted", "Runic", "Venerable", "Stalwart", "Blessed");

    private static final Pattern COCOON = Pattern.compile("^CAUGHT! You cocooned an? (.+?)!(?: \\(\\d+\\))?$");
    private static final Pattern LOOT_SHARE_LOOT = Pattern.compile("^LOOT SHARE!? You received loot for assisting (\\S+?)!(?: \\(\\d+\\))?$");
    private static final Pattern LOOT_SHARE_SHARDS = Pattern.compile(
            "^LOOT SHARE!? You received (\\d+) (.+?) Shards? for assisting (\\S+?)!(?: \\(\\d+\\))?$");

    private DianaLineParser() {
    }

    /** A mythological mob that was cocooned. */
    public record Cocoon(@NotNull MythologicalMob mob, @Nullable String tier) {
    }

    /** The Diana mob of a "CAUGHT! You cocooned ..." line, empty for other cocoons (Hunting) and other lines. */
    public static @NotNull Optional<Cocoon> parseCocoon(@NotNull String line) {
        final Matcher matcher = COCOON.matcher(line.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        final String name = matcher.group(1).trim();
        final int space = name.indexOf(' ');
        final String prefix = space > 0 ? name.substring(0, space) : null;
        if (prefix != null && TIER_PREFIXES.contains(prefix)) {
            final MythologicalMob mob = MythologicalMob.fromName(name.substring(space + 1));
            return mob == null ? Optional.empty() : Optional.of(new Cocoon(mob, prefix));
        }
        final MythologicalMob rare = MythologicalMob.fromName(name);
        return rare != null && rare.isRare() ? Optional.of(new Cocoon(rare, null)) : Optional.empty();
    }

    /** "LOOT SHARE You received loot for assisting X!": the name of the player that was assisted. */
    public static @NotNull Optional<String> parseLootShareLoot(@NotNull String line) {
        final Matcher matcher = LOOT_SHARE_LOOT.matcher(line.trim());
        return matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    /** The mob a loot share shard line is for: "LOOT SHARE! You received 2 King Minos Shards for assisting X!". */
    public static @NotNull Optional<MythologicalMob> parseLootShareShards(@NotNull String line) {
        final Matcher matcher = LOOT_SHARE_SHARDS.matcher(line.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.ofNullable(MythologicalMob.fromName(matcher.group(2)));
    }

}
