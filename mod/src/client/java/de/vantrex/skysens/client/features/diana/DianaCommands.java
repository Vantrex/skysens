package de.vantrex.skysens.client.features.diana;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import de.vantrex.skysens.client.skyblock.diana.DianaCounters;
import de.vantrex.skysens.client.skyblock.diana.DianaDropCatalog;
import de.vantrex.skysens.client.skyblock.diana.MythologicalMob;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.util.NumberUtil;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

/** The /skysens diana subtree: session or all-time Diana counters, and their reset. Profit is in !profit. */
public final class DianaCommands {

    private DianaCommands() {
    }

    public static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommands.literal("diana")
                .executes(context -> show(false))
                .then(ClientCommands.literal("alltime")
                        .executes(context -> show(true)))
                .then(ClientCommands.literal("reset")
                        .executes(context -> {
                            DianaTrackerFeature.getInstance().getSession().reset();
                            ClientUtil.sendPrefixed("§7Session Diana counters reset.");
                            return 1;
                        })
                        .then(ClientCommands.literal("alltime")
                                .executes(context -> {
                                    DianaTrackerFeature.getInstance().getTotal().reset();
                                    ClientUtil.sendPrefixed("§7All-time Diana counters reset.");
                                    return 1;
                                })));
    }

    private static int show(boolean allTime) {
        final DianaTrackerFeature feature = DianaTrackerFeature.getInstance();
        for (final String line : format(allTime ? feature.getTotal() : feature.getSession(), allTime)) {
            ClientUtil.sendPrefixed(line);
        }
        return 1;
    }

    /** The chat lines of a counter set. Pure. */
    static List<String> format(DianaCounters c, boolean allTime) {
        final List<String> lines = new ArrayList<>();
        lines.add("§6Diana " + (allTime ? "all time" : "session") + ": §f" + c.burrows + " burrows, " + c.mobs + " mobs, "
                + c.lootShareMobs + " loot share mobs");
        final StringBuilder mobs = new StringBuilder();
        for (final MythologicalMob mob : MythologicalMob.values()) {
            final long own = c.mobsByType.getOrDefault(mob.name(), 0L);
            final long ls = c.lootShareMobsByType.getOrDefault(mob.name(), 0L);
            if (mob.isRare() || own > 0) {
                mobs.append(mobs.isEmpty() ? "" : ", ").append(mob.getDisplayName()).append(' ').append(own);
                if (ls > 0) {
                    mobs.append(" (+").append(ls).append(" LS)");
                }
            }
        }
        lines.add("§7" + mobs);
        lines.add("§7Coins: §f" + NumberUtil.formatCoins(c.coins) + "§7 (not in purse, Crown of Avarice: "
                + NumberUtil.formatCoins(c.consumedCoins) + "), drops worth §f" + NumberUtil.formatCoins(c.itemValue));
        for (final DianaDropCatalog.Entry entry : DianaDropCatalog.entries()) {
            final long own = c.count(entry.key(), false);
            final long ls = c.count(entry.key(), true);
            if (own + ls == 0) {
                continue;
            }
            final StringBuilder line = new StringBuilder("§7").append(entry.displayName()).append(": §f").append(own);
            if (ls > 0) {
                line.append(" (+").append(ls).append(" LS)");
            }
            final OptionalDouble rate = c.rate(entry, false);
            if (rate.isPresent() && rate.getAsDouble() > 0) {
                line.append("§7, 1 in ").append(Math.round(1 / rate.getAsDouble()));
            }
            if (entry.source() != DianaDropCatalog.Source.TREASURE && entry.source() != DianaDropCatalog.Source.STACKABLE) {
                line.append("§7, since: §f").append(c.since(entry.key(), false));
            }
            lines.add(line.toString());
        }
        return lines;
    }

}
