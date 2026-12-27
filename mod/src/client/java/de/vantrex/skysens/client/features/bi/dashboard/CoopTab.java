package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.bi.BiQueryService;
import de.vantrex.skysens.client.bi.BiQueryService.Scope;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoopMemberDto;
import de.vantrex.skysens.shared.bi.api.CoopStateDto;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.api.StatsGroupBy;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.Nullable;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The Co-op tab: who shares the selected profile ("2 of 4 members share"), whether the player shares, the co-op
 * total and one row per member. Members who don't share never appear. Co-op data is per profile, so it needs a
 * specific profile. Every number comes from the backend ({@code member=ALL}, broken down by member).
 */
final class CoopTab {

    private static final int MEMBER_ROWS = 10;

    private CoopTab() {
    }

    /** The tab's blocks, or the problem that stopped them; both null while loading. */
    record Result(@Nullable List<Block> blocks, @Nullable BiQueryService.QueryException problem) {
        boolean loading() {
            return blocks == null && problem == null;
        }
    }

    /** The blocks shown when no single profile is selected. */
    static List<Block> pickProfile(List<Chip> profiles) {
        return ProfileChoice.blocks("Co-op data is shared per SkyBlock profile. Choose your co-op profile to see the "
                + "co-op total and each member who shares with you.", profiles);
    }

    /** The requests of the tab for one profile and range. */
    static final class Load {
        private final DashboardRange range;
        private final @Nullable String self;
        private final int coopSize;
        private final CompletableFuture<CoopStateDto> state;
        private final CompletableFuture<BreakdownResponse> profit;
        private final CompletableFuture<BreakdownResponse> active;
        private @Nullable Result result;

        /**
         * @param self     the player's UUID (their row is "You")
         * @param coopSize members of the co-op including the player as read in game, or -1 if not known
         */
        Load(BiQueryService queries, DashboardRange range, String profileId, @Nullable UUID self, int coopSize,
             long now) {
            this.range = range;
            this.self = self == null ? null : self.toString();
            this.coopSize = coopSize;
            final ZoneId zone = ZoneId.systemDefault();
            final Scope scope = new Scope(profileId, range.from(now, zone), range.to(zone), QueryParams.MEMBER_ALL);
            state = queries.coopState(profileId);
            profit = queries.breakdown(scope, EventTypes.PROFIT_GAIN, StatsGroupBy.MEMBER, MEMBER_ROWS);
            active = queries.breakdown(scope, EventTypes.TIME_ACTIVE, StatsGroupBy.MEMBER, MEMBER_ROWS);
        }

        /** Never blocks. */
        Result poll() {
            if (result != null) {
                return result;
            }
            final List<CompletableFuture<?>> all = List.of(state, profit, active);
            for (CompletableFuture<?> future : all) {
                if (!future.isDone()) {
                    return new Result(null, null);
                }
            }
            for (CompletableFuture<?> future : all) {
                if (future.isCompletedExceptionally()) {
                    BiQueryService.QueryException problem = null;
                    try {
                        future.join();
                    } catch (RuntimeException e) {
                        problem = BiQueryService.problemOf(e);
                    }
                    result = new Result(null, problem != null ? problem : new BiQueryService.QueryException(
                            BiQueryService.Problem.UNREACHABLE, "request failed"));
                    return result;
                }
            }
            result = new Result(build(state.join(), rows(profit.join()), rows(active.join())), null);
            return result;
        }

        private List<Block> build(CoopStateDto coop, Map<String, StatRow> profitBy, Map<String, StatRow> activeBy) {
            final List<Block> out = new ArrayList<>();
            final boolean sharing = Boolean.TRUE.equals(coop.sharing());
            final List<CoopMemberDto> others = coop.sharedWithMe() == null ? List.of() : coop.sharedWithMe();
            final int sharers = others.size() + (sharing ? 1 : 0);

            double totalProfit = 0;
            long totalActive = 0;
            for (StatRow row : profitBy.values()) {
                totalProfit += coins(row);
            }
            for (StatRow row : activeBy.values()) {
                totalActive += dur(row);
            }
            final String grantedTo = coop.grantedTo() == null || coop.grantedTo().isEmpty() ? null
                    : String.join(", ", coop.grantedTo().stream().map(CoopMemberDto::name).toList());
            out.add(new KpiRow(List.of(
                    new Kpi("Members sharing", coopSize > 0 ? sharers + " of " + coopSize : Integer.toString(sharers),
                            coopSize > 0 ? "of your co-op" : "co-op size not read yet"),
                    new Kpi("You share", sharing ? "Yes" : "No", sharing ? (grantedTo == null ? "nobody read yet" : "with " + coop.grantedTo().size()
                            + (coop.grantedTo().size() == 1 ? " member" : " members")) : "BI option"),
                    new Kpi("Co-op profit", Format.signedCoins(totalProfit), range.label()),
                    new Kpi("Co-op active time", Format.duration(totalActive), "all members"))));

            final List<Row> rows = new ArrayList<>();
            final double maxProfit = Math.max(1, profitBy.values().stream().mapToDouble(r -> Math.abs(coins(r)))
                    .max().orElse(1));
            rows.add(memberRow("You", self, profitBy, activeBy, maxProfit));
            for (CoopMemberDto member : others) {
                rows.add(memberRow(member.name(), member.uuid(), profitBy, activeBy, maxProfit));
            }
            out.add(new Table("Per member", List.of("Member", "Profit", "Active time", "Profit / hour"), rows,
                    "No members"));

            if (others.isEmpty()) {
                out.add(new Note("Nobody shares with you yet",
                        "Co-op members appear here once they turn on \"Share with Co-op\" in their SkySens BI options. "
                                + "Members who don't share are never shown.", NoteKind.INFO));
            } else {
                out.add(new Note("Every tab per member",
                        "On a tab like Overview, pick \"Co-op total\" or a member next to the profile to see "
                                + "it for them (not in the Session range).",
                        NoteKind.INFO));
            }
            if (sharing && grantedTo != null) {
                out.add(new Note("You share with", grantedTo, NoteKind.INFO));
            }
            if (!sharing) {
                out.add(new Note("You don't share this profile",
                        "Turn on \"Share with Co-op\" in the BI options so your co-op sees your data too. SkySens "
                                + "shares with the members it reads from the co-op list in your tab list on your "
                                + "private island.", NoteKind.INFO));
            }
            return out;
        }
    }

    private static Row memberRow(String name, @Nullable String uuid, Map<String, StatRow> profitBy,
                                 Map<String, StatRow> activeBy, double maxProfit) {
        final StatRow profit = uuid == null ? null : profitBy.get(uuid);
        final StatRow active = uuid == null ? null : activeBy.get(uuid);
        final double coins = profit == null ? 0 : coins(profit);
        final long ms = active == null ? 0 : dur(active);
        final String perHour = ms < 60_000L ? "-" : Format.signedCoins(coins / (ms / 3_600_000.0));
        return new Row(List.of(name, Format.signedCoins(coins), Format.duration(ms), perHour),
                (float) (Math.abs(coins) / maxProfit));
    }

    private static Map<String, StatRow> rows(BreakdownResponse response) {
        final Map<String, StatRow> byMember = new HashMap<>();
        if (response.rows() != null) {
            for (StatRow row : response.rows()) {
                if (row.group() != null) {
                    byMember.put(row.group().toLowerCase(Locale.ROOT), row);
                }
            }
        }
        return byMember;
    }

    private static double coins(StatRow row) {
        return row.coins() == null ? 0 : row.coins();
    }

    private static long dur(StatRow row) {
        return row.durationMs() == null ? 0 : row.durationMs();
    }
}
