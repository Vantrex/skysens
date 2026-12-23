package de.vantrex.skysens.client.features.dungeon;

import de.vantrex.skysens.client.chatcommand.ChatCommand;
import de.vantrex.skysens.client.chatcommand.ChatCommandContext;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.dungeon.config.RunStatsAccordion;
import de.vantrex.skysens.client.util.ChatLimits;
import de.vantrex.skysens.client.util.NumberUtil;
import de.vantrex.skysens.client.util.TimeUtil;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code !runs [floor] [day|alltime]} sends the dungeon run stats of this session (or today, or all time) for the most
 * recent floor (or the given one), e.g.
 * "M7: 5 runs | avg 6m02s (best 5m41s) | S+ 80% | 0.4 deaths/run | chests +38.2M (7.6M/run, 76.0M/h)".
 * When runs lost time to server lag, the average without lag follows the average: "avg 6m02s, 5m55s without lag".
 * The fields are configurable. When several floors were run, the total run count and chest profit are appended.
 */
public class RunsCommand implements ChatCommand {

    @Override
    public @NotNull String name() {
        return "runs";
    }

    @Override
    public @NotNull String description() {
        return "Shows my dungeon run stats of this session, today or all time";
    }

    @Override
    public @NotNull String usage() {
        return "[floor] [day|alltime]";
    }

    @Override
    public boolean isEnabled() {
        return SkysensConfig.getInstance().chatCommandsCategory.commands.runs
                && SkysensConfig.getInstance().dungeonCategory.runStats.enabled;
    }

    @Override
    public void execute(@NotNull ChatCommandContext context) {
        DungeonRunStats.Scope scope = DungeonRunStats.Scope.SESSION;
        String query = null;
        for (final String arg : context.args()) {
            final DungeonRunStats.Scope parsed = DungeonRunStats.Scope.parse(arg);
            if (parsed != null) {
                scope = parsed;
            } else {
                query = arg;
            }
        }
        final DungeonRunStats stats = DungeonRunStats.getInstance();
        final String floor = query != null ? stats.find(scope, query) : stats.getLatestFloor(scope);
        final DungeonRunStats.FloorStats floorStats = floor == null ? null : stats.get(scope, floor);
        if (floorStats == null) {
            context.reply((query != null ? "No " + query.toUpperCase(Locale.ROOT) + " runs " : "No dungeon runs ")
                    + scope.noRunsSuffix);
            return;
        }
        final RunStatsAccordion config = SkysensConfig.getInstance().dungeonCategory.runStats;
        // the most important parts first: parts at the end are dropped when the reply would be too long
        final List<String> parts = new ArrayList<>();
        parts.add(switch (scope) {
            case SESSION -> "";
            case DAY -> "Today ";
            case ALL_TIME -> "All-time ";
        } + floor + ": " + floorStats.runs + (floorStats.runs == 1 ? " run" : " runs"));
        if (floorStats.runs > 0) {
            if (config.replyTimes) {
                final StringBuilder times = new StringBuilder("avg ").append(TimeUtil.formatRunTime(floorStats.avgSeconds()));
                if (floorStats.lagMillis > 0) {
                    times.append(", ").append(TimeUtil.formatRunTime(floorStats.avgLagFreeSeconds())).append(" without lag");
                }
                parts.add(times.append(" (best ").append(TimeUtil.formatRunTime(floorStats.bestSeconds)).append(")").toString());
            }
            if (config.replyScore) {
                parts.add("S+ " + Math.round(floorStats.sPlusRate() * 100) + "%");
            }
            if (config.replyDeaths) {
                parts.add(String.format(Locale.ROOT, "%.1f deaths/run", floorStats.deathsPerRun()));
            }
        }
        if (config.replyProfit && floorStats.chests > 0) {
            final StringBuilder chests = new StringBuilder("chests ").append(signed(floorStats.chestProfit));
            if (floorStats.runs > 0) {
                chests.append(" (").append(signed(floorStats.chestProfitPerRun())).append("/run, ")
                        .append(signed(floorStats.chestProfitPerHour())).append("/h)");
            }
            parts.add(chests.toString());
        }
        final int totalRuns = stats.getTotalRuns(scope);
        if (totalRuns > floorStats.runs) {
            final StringBuilder total = new StringBuilder().append(totalRuns).append(" runs total");
            final double totalProfit = stats.getTotalChestProfit(scope);
            if (config.replyProfit && totalProfit != floorStats.chestProfit) {
                total.append(", chests ").append(signed(totalProfit));
            }
            parts.add(total.toString());
        }
        context.reply(ChatLimits.joinFitting(parts, " | ", context.maxReplyLength()));
    }

    private static String signed(double coins) {
        return (coins < 0 ? "-" : "+") + NumberUtil.formatCoins(Math.abs(coins));
    }

}
