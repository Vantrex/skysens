package de.vantrex.skysens.backend.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.backend.query.domain.TimeBuckets;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoverageResponse;
import de.vantrex.skysens.shared.bi.api.DeleteResult;
import de.vantrex.skysens.shared.bi.api.LatestResponse;
import de.vantrex.skysens.shared.bi.api.SeriesPoint;
import de.vantrex.skysens.shared.bi.api.SeriesResponse;
import de.vantrex.skysens.shared.bi.api.SnapshotDto;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.api.TotalsResponse;
import de.vantrex.skysens.shared.bi.api.TrackedInterval;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class StatsApiTest extends BiApiTestSupport {

    private static final long T0 = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli(); // a Monday
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 24 * HOUR;
    private static final UUID P1 = UUID.randomUUID();
    private static final UUID P2 = UUID.randomUUID();

    private <T> T getJson(String pathAndQuery, Class<T> type) throws Exception {
        String body = mvc.perform(get(pathAndQuery).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readValue(body, type);
    }

    @Test
    void totalsSumPerTypeWithPrefixAndExactFilters() throws Exception {
        ingest(ev("profit.gain", "DELTA", T0).key("Dungeons").coins(100).profile(P1).dto(),
                ev("profit.gain", "DELTA", T0 + 1).key("Slayer").coins(50).profile(P1).dto(),
                ev("drop.item", "DELTA", T0 + 2).key("WHEAT").amount(3).coins(9).profile(P1).dto(),
                ev("time.active", "SPAN", T0 + 3).duration(60_000).profile(P1).dto(),
                ev("time.active", "SPAN", T0 + 4).duration(30_000).profile(P1).dto(),
                ev("pet_x.levelup", "MARK", T0 + 5).profile(P1).dto(),
                ev("petxx.levelup", "MARK", T0 + 6).profile(P1).dto());

        TotalsResponse all = getJson(ApiPaths.STATS_TOTALS, TotalsResponse.class);
        assertThat(all.rows()).containsExactly(
                new StatRow("drop.item", 1L, 3.0, 9.0, null, 9.0, null),
                new StatRow("pet_x.levelup", 1L, null, null, null, null, null),
                new StatRow("petxx.levelup", 1L, null, null, null, null, null),
                new StatRow("profit.gain", 2L, null, 150.0, null, 150.0, null),
                new StatRow("time.active", 2L, null, null, 90_000L, null, null));

        TotalsResponse filtered = getJson(ApiPaths.STATS_TOTALS + "?types=profit.,time.active", TotalsResponse.class);
        assertThat(filtered.rows()).extracting(StatRow::group).containsExactly("profit.gain", "time.active");

        // '_' in a prefix is literal, not a LIKE wildcard: "pet_x." must not match "petxx.levelup".
        TotalsResponse underscore = getJson(ApiPaths.STATS_TOTALS + "?types=pet_x.", TotalsResponse.class);
        assertThat(underscore.rows()).extracting(StatRow::group).containsExactly("pet_x.levelup");
        // An exact type doesn't match longer types.
        assertThat(getJson(ApiPaths.STATS_TOTALS + "?types=profit.gai", TotalsResponse.class).rows()).isEmpty();
    }

    @Test
    void coinsInAndOutAreSeparatedPerKey() throws Exception {
        ingest(ev("coins.change", "DELTA", T0).key("BANK").coins(1000).dto(),
                ev("coins.change", "DELTA", T0 + 1).key("BANK").coins(-300).dto(),
                ev("coins.change", "DELTA", T0 + 2).key("TRADE").coins(-50).dto());
        BreakdownResponse byReason = getJson(ApiPaths.STATS_BREAKDOWN + "?type=coins.change&groupBy=key",
                BreakdownResponse.class);
        assertThat(byReason.rows()).containsExactly(
                new StatRow("BANK", 2L, null, 700.0, null, 1000.0, -300.0),
                new StatRow("TRADE", 1L, null, -50.0, null, null, -50.0));
        assertThat(getJson(ApiPaths.STATS_TOTALS, TotalsResponse.class).rows())
                .containsExactly(new StatRow("coins.change", 3L, null, 650.0, null, 1000.0, -350.0));
        assertThat(getJson(ApiPaths.STATS_SERIES + "?type=coins.change&bucket=DAY", SeriesResponse.class).points())
                .extracting(SeriesPoint::coinsIn, SeriesPoint::coinsOut)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1000.0, -350.0));
    }

    @Test
    void totalsFilterByRangeAndProfileIncludingUnknown() throws Exception {
        ingest(ev("profit.gain", "DELTA", T0).coins(1).profile(P1).dto(),
                ev("profit.gain", "DELTA", T0 + HOUR).coins(2).profile(P2).dto(),
                ev("profit.gain", "DELTA", T0 + 2 * HOUR).coins(4).source("import").dto());

        assertThat(coins(ApiPaths.STATS_TOTALS + "?profile=" + P1)).isEqualTo(1.0);
        assertThat(coins(ApiPaths.STATS_TOTALS + "?profile=" + P2)).isEqualTo(2.0);
        assertThat(coins(ApiPaths.STATS_TOTALS + "?profile=unknown")).isEqualTo(4.0);
        assertThat(coins(ApiPaths.STATS_TOTALS)).isEqualTo(7.0);
        // from inclusive, to exclusive
        assertThat(coins(ApiPaths.STATS_TOTALS + "?from=" + T0 + "&to=" + (T0 + HOUR))).isEqualTo(1.0);
        assertThat(coins(ApiPaths.STATS_TOTALS + "?from=" + (T0 + HOUR))).isEqualTo(6.0);
    }

    private Double coins(String query) throws Exception {
        List<StatRow> rows = getJson(query, TotalsResponse.class).rows();
        return rows.isEmpty() ? null : rows.getFirst().coins();
    }

    @Test
    void totalsReportTrackedTime() throws Exception {
        UUID session = UUID.randomUUID();
        ingest(ev("session.start", "MARK", T0).session(session).dto(),
                ev("profit.gain", "DELTA", T0 + HOUR).coins(10).session(session).dto(),
                ev("session.end", "MARK", T0 + 2 * HOUR).session(session).dto());
        TotalsResponse totals = getJson(ApiPaths.STATS_TOTALS + "?from=" + (T0 + HOUR) + "&to=" + (T0 + 3 * HOUR),
                TotalsResponse.class);
        assertThat(totals.trackedMs()).isEqualTo(HOUR);
        assertThat(totals.from()).isEqualTo(T0 + HOUR);
    }

    @Test
    void breakdownGroupsAndSortsByCoins() throws Exception {
        ingest(ev("drop.item", "DELTA", T0).key("A").coins(10).amount(1).dto(),
                ev("drop.item", "DELTA", T0).key("B").coins(500).amount(1).island("dynamic").dto(),
                ev("drop.item", "DELTA", T0).key("A").coins(20).amount(2).dto(),
                ev("drop.item", "DELTA", T0).key("C").amount(7).dto(),
                ev("drop.item", "DELTA", T0).coins(1).dto(),
                ev("profit.gain", "DELTA", T0).key("A").coins(9999).dto());

        BreakdownResponse byKey = getJson(ApiPaths.STATS_BREAKDOWN + "?type=drop.item&groupBy=key",
                BreakdownResponse.class);
        assertThat(byKey.groupBy()).isEqualTo("KEY");
        assertThat(byKey.rows()).containsExactly(
                new StatRow("B", 1L, 1.0, 500.0, null, 500.0, null),
                new StatRow("A", 2L, 3.0, 30.0, null, 30.0, null),
                new StatRow(null, 1L, null, 1.0, null, 1.0, null),
                new StatRow("C", 1L, 7.0, null, null, null, null));

        BreakdownResponse byIsland = getJson(ApiPaths.STATS_BREAKDOWN + "?type=drop.item&groupBy=island&limit=1",
                BreakdownResponse.class);
        assertThat(byIsland.rows()).containsExactly(new StatRow("dynamic", 1L, 1.0, 500.0, null, 500.0, null));

        BreakdownResponse byMember = getJson(ApiPaths.STATS_BREAKDOWN + "?type=drop.item&groupBy=MEMBER",
                BreakdownResponse.class);
        assertThat(byMember.rows()).extracting(StatRow::group).containsExactly(player.toString());

        for (String bad : new String[] {"?groupBy=key", "?type=drop.item&groupBy=attributes", "?type=Bad Type"}) {
            mvc.perform(get(ApiPaths.STATS_BREAKDOWN + bad).header(HttpHeaders.AUTHORIZATION, bearer()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
    }

    @Test
    void seriesBucketsInUtc() throws Exception {
        long monday = Instant.parse("2026-11-16T00:00:00Z").toEpochMilli(); // a Monday, in the past (no clamping)
        ingest(ev("profit.gain", "DELTA", monday + 10 * HOUR + 5).key("X").coins(1).dto(),
                ev("profit.gain", "DELTA", monday + 10 * HOUR + 59 * 60_000).key("Y").coins(2).dto(),
                ev("profit.gain", "DELTA", monday + 11 * HOUR).key("X").coins(4).dto(),
                ev("profit.gain", "DELTA", monday + 3 * DAY).key("X").coins(8).dto(),
                ev("profit.gain", "DELTA", monday - 1).key("X").coins(16).dto());

        SeriesResponse hourly = getJson(ApiPaths.STATS_SERIES + "?type=profit.gain&bucket=HOUR&from=" + monday,
                SeriesResponse.class);
        assertThat(hourly.points()).containsExactly(
                new SeriesPoint(monday + 10 * HOUR, 2L, null, 3.0, null, 3.0, null),
                new SeriesPoint(monday + 11 * HOUR, 1L, null, 4.0, null, 4.0, null),
                new SeriesPoint(monday + 3 * DAY, 1L, null, 8.0, null, 8.0, null));

        SeriesResponse daily = getJson(ApiPaths.STATS_SERIES + "?type=profit.gain&bucket=day&key=X",
                SeriesResponse.class);
        assertThat(daily.key()).isEqualTo("X");
        assertThat(daily.points()).containsExactly(
                new SeriesPoint(monday - DAY, 1L, null, 16.0, null, 16.0, null),
                new SeriesPoint(monday, 2L, null, 5.0, null, 5.0, null),
                new SeriesPoint(monday + 3 * DAY, 1L, null, 8.0, null, 8.0, null));

        // Weeks start on Monday 00:00 UTC: Sunday's event is in the previous week.
        SeriesResponse weekly = getJson(ApiPaths.STATS_SERIES + "?type=profit.gain&bucket=WEEK", SeriesResponse.class);
        assertThat(weekly.points()).containsExactly(
                new SeriesPoint(monday - 7 * DAY, 1L, null, 16.0, null, 16.0, null),
                new SeriesPoint(monday, 4L, null, 15.0, null, 15.0, null));
    }

    private static long utc(String instant) {
        return Instant.parse(instant).toEpochMilli();
    }

    private List<SeriesPoint> series(String query) throws Exception {
        return getJson(ApiPaths.STATS_SERIES + "?type=profit.gain&" + query, SeriesResponse.class).points();
    }

    @Test
    void seriesInATimeZoneAcrossDstFallBack() throws Exception {
        // Europe/Berlin leaves summer time on 2026-10-25: 03:00 CEST becomes 02:00 CET (01:00 UTC).
        ingest(ev("profit.gain", "DELTA", utc("2026-10-24T22:30:00Z")).coins(1).dto(),  // Sun 00:30 CEST
                ev("profit.gain", "DELTA", utc("2026-10-25T00:10:00Z")).coins(2).dto(),  // 02:10 CEST
                ev("profit.gain", "DELTA", utc("2026-10-25T01:10:00Z")).coins(4).dto(),  // 02:10 CET (again)
                ev("profit.gain", "DELTA", utc("2026-10-25T22:30:00Z")).coins(8).dto(),  // Sun 23:30 CET
                ev("profit.gain", "DELTA", utc("2026-10-25T23:30:00Z")).coins(16).dto()); // Mon 00:30 CET

        SeriesResponse daily = getJson(ApiPaths.STATS_SERIES + "?type=profit.gain&bucket=DAY&tz=Europe/Berlin",
                SeriesResponse.class);
        assertThat(daily.timeZone()).isEqualTo("Europe/Berlin");
        // Sunday has 25 hours and starts at 22:00 UTC (CEST), Monday at 23:00 UTC (CET).
        assertThat(daily.points()).extracting(SeriesPoint::bucketStart, SeriesPoint::coins).containsExactly(
                org.assertj.core.groups.Tuple.tuple(utc("2026-10-24T22:00:00Z"), 15.0),
                org.assertj.core.groups.Tuple.tuple(utc("2026-10-25T23:00:00Z"), 16.0));

        // The repeated local hour 02:00 is two buckets.
        assertThat(series("bucket=HOUR&tz=Europe/Berlin&from=" + utc("2026-10-25T00:00:00Z") + "&to="
                + utc("2026-10-25T02:00:00Z")))
                .extracting(SeriesPoint::bucketStart, SeriesPoint::coins).containsExactly(
                        org.assertj.core.groups.Tuple.tuple(utc("2026-10-25T00:00:00Z"), 2.0),
                        org.assertj.core.groups.Tuple.tuple(utc("2026-10-25T01:00:00Z"), 4.0));

        // Weeks start Monday 00:00 local: Monday 2026-10-19 00:00 CEST and Monday 2026-10-26 00:00 CET.
        assertThat(series("bucket=WEEK&tz=Europe/Berlin"))
                .extracting(SeriesPoint::bucketStart, SeriesPoint::coins).containsExactly(
                        org.assertj.core.groups.Tuple.tuple(utc("2026-10-18T22:00:00Z"), 15.0),
                        org.assertj.core.groups.Tuple.tuple(utc("2026-10-25T23:00:00Z"), 16.0));

        // Default is UTC.
        SeriesResponse utcDaily = getJson(ApiPaths.STATS_SERIES + "?type=profit.gain&bucket=DAY", SeriesResponse.class);
        assertThat(utcDaily.timeZone()).isEqualTo("UTC");
        assertThat(utcDaily.points()).extracting(SeriesPoint::bucketStart).containsExactly(
                utc("2026-10-24T00:00:00Z"), utc("2026-10-25T00:00:00Z"));
    }

    @Test
    void seriesInAQuarterHourOffsetZone() throws Exception {
        // Asia/Kathmandu is UTC+05:45: local midnight is 18:15 UTC.
        ingest(ev("profit.gain", "DELTA", utc("2026-11-01T18:10:00Z")).coins(1).dto(),
                ev("profit.gain", "DELTA", utc("2026-11-01T18:20:00Z")).coins(2).dto());
        assertThat(series("bucket=DAY&tz=Asia/Kathmandu"))
                .extracting(SeriesPoint::bucketStart, SeriesPoint::coins).containsExactly(
                        org.assertj.core.groups.Tuple.tuple(utc("2026-10-31T18:15:00Z"), 1.0),
                        org.assertj.core.groups.Tuple.tuple(utc("2026-11-01T18:15:00Z"), 2.0));
    }

    @Test
    void invalidTimeZoneIs400() throws Exception {
        // The last two are valid ids, but their offsets don't fit the 15-minute slices of the series query.
        for (String tz : new String[] {"Mars/Olympus", "CEST+", "Europe/", "%2B01:07", "UTC%2B00:00:30"}) {
            mvc.perform(get(ApiPaths.STATS_SERIES + "?type=profit.gain&tz=" + tz)
                            .header(HttpHeaders.AUTHORIZATION, bearer()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
    }

    @Test
    void dayBucketsAcrossDstSpringForward() {
        // Europe/Berlin 2026-03-29 has 23 hours.
        java.time.ZoneId berlin = java.time.ZoneId.of("Europe/Berlin");
        assertThat(TimeBuckets.bucketStart(Instant.parse("2026-03-29T21:59:00Z"),
                de.vantrex.skysens.shared.bi.api.SeriesBucket.DAY, berlin)).isEqualTo(utc("2026-03-28T23:00:00Z"));
        assertThat(TimeBuckets.bucketStart(Instant.parse("2026-03-29T22:00:00Z"),
                de.vantrex.skysens.shared.bi.api.SeriesBucket.DAY, berlin)).isEqualTo(utc("2026-03-29T22:00:00Z"));
        // 01:30 UTC is 03:30 CEST; the hour 02:00 local doesn't exist.
        assertThat(TimeBuckets.bucketStart(Instant.parse("2026-03-29T01:30:00Z"),
                de.vantrex.skysens.shared.bi.api.SeriesBucket.HOUR, berlin)).isEqualTo(utc("2026-03-29T01:00:00Z"));
    }

    @Test
    void seriesLastIsTheNewestSnapshotPerBucket() throws Exception {
        long monday = Instant.parse("2026-11-16T00:00:00Z").toEpochMilli();
        ingest(ev("coins.purse", "SNAPSHOT", monday + 10 * HOUR + 5 * 60_000).amount(100).dto(),
                // newer reading in another 15-minute slice of the same hour wins
                ev("coins.purse", "SNAPSHOT", monday + 10 * HOUR + 50 * 60_000).amount(300).dto(),
                ev("coins.purse", "SNAPSHOT", monday + 10 * HOUR + 20 * 60_000).amount(200).dto(),
                // a second key is added to the first
                ev("coins.purse", "SNAPSHOT", monday + 10 * HOUR + 1).key("PIGGY").amount(7).dto(),
                ev("coins.purse", "SNAPSHOT", monday + 12 * HOUR).amount(50).dto(),
                // not a snapshot: counted in the sums, never the last reading
                ev("coins.purse", "DELTA", monday + 12 * HOUR + 1).amount(9999).dto());

        String path = ApiPaths.STATS_SERIES + "?type=coins.purse&bucket=HOUR&from=" + monday;
        assertThat(getJson(path + "&last=true", SeriesResponse.class).points())
                .extracting(SeriesPoint::bucketStart, SeriesPoint::count, SeriesPoint::last).containsExactly(
                        org.assertj.core.groups.Tuple.tuple(monday + 10 * HOUR, 4L, 307.0),
                        org.assertj.core.groups.Tuple.tuple(monday + 12 * HOUR, 2L, 50.0));
        assertThat(getJson(path + "&last=TRUE&key=PIGGY", SeriesResponse.class).points())
                .extracting(SeriesPoint::last).containsExactly(7.0);
        // without the flag nothing is computed
        assertThat(getJson(path, SeriesResponse.class).points()).extracting(SeriesPoint::last)
                .containsOnlyNulls();
        mvc.perform(get(path + "&last=yes").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void attributeFilterMatchesExactlyOnePair() throws Exception {
        ingest(ev("drop.item", "DELTA", T0).key("A").coins(1).attributes(Map.of("slayerBoss", "REVENANT_5",
                        "activity", "Slayer")).dto(),
                ev("drop.item", "DELTA", T0 + 1).key("B").coins(2).attributes(Map.of("slayerBoss", "REVENANT_5")).dto(),
                // another value, a longer value and '_' as a wildcard must not match
                ev("drop.item", "DELTA", T0 + 2).key("A").coins(4).attributes(Map.of("slayerBoss", "REVENANT_4")).dto(),
                ev("drop.item", "DELTA", T0 + 3).key("A").coins(8).attributes(Map.of("slayerBoss", "REVENANT_50")).dto(),
                ev("drop.item", "DELTA", T0 + 4).key("A").coins(16).attributes(Map.of("slayerBoss", "REVENANTx5")).dto(),
                // the pair inside another attribute's value is escaped in the JSON text: no match
                ev("drop.item", "DELTA", T0 + 5).key("A").coins(32)
                        .attributes(Map.of("note", "\"slayerBoss\":\"REVENANT_5\"")).dto(),
                ev("drop.item", "DELTA", T0 + 6).key("A").coins(64).dto(),
                ev("profit.gain", "DELTA", T0 + 7).key("Slayer").coins(-100)
                        .attributes(Map.of("slayerBoss", "REVENANT_5")).dto());
        String attr = "&attr=slayerBoss:REVENANT_5";

        TotalsResponse totals = getJson(ApiPaths.STATS_TOTALS + "?types=drop.item" + attr, TotalsResponse.class);
        assertThat(totals.rows()).extracting(StatRow::group, StatRow::count, StatRow::coins)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("drop.item", 2L, 3.0));
        BreakdownResponse byItem = getJson(ApiPaths.STATS_BREAKDOWN + "?type=drop.item&groupBy=key" + attr,
                BreakdownResponse.class);
        assertThat(byItem.rows()).extracting(StatRow::group, StatRow::coins).containsExactly(
                org.assertj.core.groups.Tuple.tuple("B", 2.0), org.assertj.core.groups.Tuple.tuple("A", 1.0));
        assertThat(getJson(ApiPaths.STATS_SERIES + "?type=profit.gain&bucket=DAY" + attr, SeriesResponse.class)
                .points()).extracting(SeriesPoint::coins).containsExactly(-100.0);
        assertThat(getJson(ApiPaths.EVENTS + "?types=drop.item&attr=activity:Slayer",
                de.vantrex.skysens.shared.bi.api.EventPage.class).events()).hasSize(1);

        for (String bad : new String[] {"slayerBoss", ":x", "slayer%22Boss:x", "slayerBoss:", "1a:x",
                "slayerBoss:a%22b", "slayerBoss:a%5Cb"}) {
            mvc.perform(get(ApiPaths.STATS_TOTALS + "?attr=" + bad).header(HttpHeaders.AUTHORIZATION, bearer()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
    }

    @Test
    void latestReturnsNewestSnapshotPerKey() throws Exception {
        ingest(ev("coins.purse", "SNAPSHOT", T0).amount(100).dto(),
                ev("coins.purse", "SNAPSHOT", T0 + 5).amount(250).dto(),
                ev("collection.count", "SNAPSHOT", T0).key("WHEAT").amount(10).dto(),
                ev("collection.count", "SNAPSHOT", T0 + 9).key("WHEAT").amount(30).attributes(Map.of("tier", "3")).dto(),
                ev("collection.count", "SNAPSHOT", T0 + 1).key("CARROT").amount(5).dto(),
                // Not a SNAPSHOT: ignored even though newer.
                ev("collection.count", "DELTA", T0 + 99).key("WHEAT").amount(1).dto());

        LatestResponse purse = getJson(ApiPaths.STATS_LATEST + "?type=coins.purse", LatestResponse.class);
        assertThat(purse.snapshots()).containsExactly(new SnapshotDto(player.toString(), null, 250.0, T0 + 5, null));

        LatestResponse collections = getJson(ApiPaths.STATS_LATEST + "?type=collection.count", LatestResponse.class);
        assertThat(collections.snapshots()).containsExactly(
                new SnapshotDto(player.toString(), "CARROT", 5.0, T0 + 1, null),
                new SnapshotDto(player.toString(), "WHEAT", 30.0, T0 + 9, Map.of("tier", "3")));

        LatestResponse wheat = getJson(ApiPaths.STATS_LATEST + "?type=collection.count&key=WHEAT", LatestResponse.class);
        assertThat(wheat.snapshots()).extracting(SnapshotDto::amount).containsExactly(30.0);
    }

    @Test
    void coverageFromSessionMarkers() throws Exception {
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();
        UUID imported = UUID.randomUUID();
        ingest(
                // Session 1: start before the profile is known, events on P1, BI off and on, then a crash (no end).
                ev("session.start", "MARK", T0).session(s1).dto(),
                ev("profit.gain", "DELTA", T0 + 10).session(s1).profile(P1).coins(1).dto(),
                ev("session.end", "MARK", T0 + HOUR).session(s1).profile(P1).dto(),
                ev("session.start", "MARK", T0 + 2 * HOUR).session(s1).profile(P1).dto(),
                ev("profit.gain", "DELTA", T0 + 3 * HOUR).session(s1).profile(P1).coins(1).dto(),
                // Session 2 on P2.
                ev("session.start", "MARK", T0 + 5 * HOUR).session(s2).profile(P2).dto(),
                ev("session.end", "MARK", T0 + 6 * HOUR).session(s2).profile(P2).dto(),
                // Imported data has no markers: not tracked.
                ev("profit.gain", "DELTA", T0 + 4 * HOUR).session(imported).source("import").coins(5).dto());

        String me = player.toString();
        CoverageResponse all = getJson(ApiPaths.STATS_COVERAGE, CoverageResponse.class);
        assertThat(all.intervals()).containsExactly(
                new TrackedInterval(T0, T0 + HOUR, me),
                new TrackedInterval(T0 + 2 * HOUR, T0 + 3 * HOUR, me),
                new TrackedInterval(T0 + 5 * HOUR, T0 + 6 * HOUR, me));
        assertThat(all.trackedMs()).isEqualTo(3 * HOUR);

        CoverageResponse p1 = getJson(ApiPaths.STATS_COVERAGE + "?profile=" + P1, CoverageResponse.class);
        assertThat(p1.intervals()).containsExactly(
                new TrackedInterval(T0, T0 + HOUR, me),
                new TrackedInterval(T0 + 2 * HOUR, T0 + 3 * HOUR, me));

        CoverageResponse p2Clipped = getJson(ApiPaths.STATS_COVERAGE + "?profile=" + P2 + "&from="
                + (T0 + 5 * HOUR + 1000) + "&to=" + (T0 + 7 * HOUR), CoverageResponse.class);
        assertThat(p2Clipped.intervals()).containsExactly(new TrackedInterval(T0 + 5 * HOUR + 1000, T0 + 6 * HOUR, me));

        assertThat(getJson(ApiPaths.STATS_COVERAGE + "?profile=unknown", CoverageResponse.class).intervals()).isEmpty();
        // A range that only overlaps a session's untracked gap.
        assertThat(getJson(ApiPaths.STATS_COVERAGE + "?from=" + (T0 + HOUR) + "&to=" + (T0 + 2 * HOUR),
                CoverageResponse.class).trackedMs()).isZero();
    }

    @Test
    void otherMembersAreForbiddenUntilCoopSharing() throws Exception {
        UUID other = UUID.randomUUID();
        ingest(other, ev("profit.gain", "DELTA", T0).coins(100).dto());
        ingest(ev("profit.gain", "DELTA", T0).coins(1).dto());

        mvc.perform(get(ApiPaths.STATS_TOTALS + "?member=" + other).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.FORBIDDEN));
        assertThat(coins(ApiPaths.STATS_TOTALS + "?member=ALL")).isEqualTo(1.0);
        assertThat(coins(ApiPaths.STATS_TOTALS + "?member=" + player)).isEqualTo(1.0);
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?member=x").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void badParametersAre400() throws Exception {
        for (String query : new String[] {"?from=abc", "?from=10&to=5", "?profile=nope", "?types=Bad",
                "?from=-1", "?to=" + Long.MAX_VALUE, "?to=253402300800000"}) {
            mvc.perform(get(ApiPaths.STATS_TOTALS + query).header(HttpHeaders.AUTHORIZATION, bearer()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
        mvc.perform(get(ApiPaths.STATS_SERIES + "?type=x&bucket=MONTH").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ApiPaths.STATS_TOTALS)).andExpect(status().isUnauthorized());
    }

    @Test
    void deleteMyDataByProfileUnknownAndAll() throws Exception {
        ingest(ev("profit.gain", "DELTA", T0).coins(1).profile(P1).dto(),
                ev("profit.gain", "DELTA", T0).coins(2).profile(P2).dto(),
                // In a session of its own (like the legacy import), so it belongs to no profile.
                ev("profit.gain", "DELTA", T0).coins(4).session(UUID.randomUUID()).dto());
        UUID other = UUID.randomUUID();
        ingest(other, ev("profit.gain", "DELTA", T0).coins(100).profile(P1).dto());

        assertThat(deleteData("?profile=" + P1).deletedEvents()).isEqualTo(1);
        assertThat(coins(ApiPaths.STATS_TOTALS)).isEqualTo(6.0);
        mvc.perform(get(ApiPaths.PROFILES).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].profileId").value(P2.toString()));

        assertThat(deleteData("?profile=unknown").deletedEvents()).isEqualTo(1);
        assertThat(coins(ApiPaths.STATS_TOTALS)).isEqualTo(2.0);

        assertThat(deleteData("").deletedEvents()).isEqualTo(1);
        assertThat(getJson(ApiPaths.STATS_TOTALS, TotalsResponse.class).rows()).isEmpty();
        mvc.perform(get(ApiPaths.PROFILES).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(jsonPath("$.length()").value(0));

        // Another player's data is untouched.
        String body = mvc.perform(get(ApiPaths.STATS_TOTALS).header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andReturn().getResponse().getContentAsString();
        assertThat(json.readValue(body, TotalsResponse.class).rows().getFirst().coins()).isEqualTo(100.0);

        // Events can be ingested again after a delete.
        assertThat(ingest(ev("profit.gain", "DELTA", T0).coins(1).dto()).accepted()).isEqualTo(1);
    }

    @Test
    void deletingAProfileAlsoDeletesItsEventsRecordedBeforeTheProfileWasKnown() throws Exception {
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();
        UUID legacy = UUID.randomUUID();
        ingest(// s1: starts without a profile, then P1, then switches to P2.
                ev("session.start", "MARK", T0).session(s1).dto(),
                ev("profit.gain", "DELTA", T0 + 1).session(s1).coins(1).profile(P1).dto(),
                ev("profit.gain", "DELTA", T0 + 2).session(s1).coins(2).dto(),
                ev("profit.gain", "DELTA", T0 + 3).session(s1).coins(4).profile(P2).dto(),
                ev("profit.gain", "DELTA", T0 + 4).session(s1).coins(8).dto(),
                // s2: only P2, with a leading event without a profile.
                ev("session.start", "MARK", T0).session(s2).dto(),
                ev("profit.gain", "DELTA", T0 + 1).session(s2).coins(16).profile(P2).dto(),
                // A session that never knows its profile.
                ev("profit.gain", "DELTA", T0).session(legacy).coins(32).dto());

        // P1's own event, the session.start before it and the event without a profile after it.
        assertThat(deleteData("?profile=" + P1).deletedEvents()).isEqualTo(3);
        assertThat(coins(ApiPaths.STATS_TOTALS + "?types=profit.gain")).isEqualTo(60.0);
        assertThat(getJson(ApiPaths.EVENTS + "?types=session.start", de.vantrex.skysens.shared.bi.api.EventPage.class)
                .events()).hasSize(1);

        // P2: two own events, one after it in s1, the session.start of s2. The legacy session stays.
        assertThat(deleteData("?profile=" + P2).deletedEvents()).isEqualTo(4);
        assertThat(coins(ApiPaths.STATS_TOTALS)).isEqualTo(32.0);
    }

    private DeleteResult deleteData(String query) throws Exception {
        String body = mvc.perform(delete(ApiPaths.ME_DATA + query).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readValue(body, DeleteResult.class);
    }
}
