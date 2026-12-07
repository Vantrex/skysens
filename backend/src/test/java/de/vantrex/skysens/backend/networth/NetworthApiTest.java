package de.vantrex.skysens.backend.networth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.backend.coop.application.port.out.NameLookup;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
import de.vantrex.skysens.backend.networth.application.service.NetworthRetentionJob;
import de.vantrex.skysens.backend.query.domain.TimeBuckets;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.EventPage;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.api.NetworthCategoryDto;
import de.vantrex.skysens.shared.bi.api.NetworthContainerDto;
import de.vantrex.skysens.shared.bi.api.NetworthItemDto;
import de.vantrex.skysens.shared.bi.api.NetworthItemsResponse;
import de.vantrex.skysens.shared.bi.api.NetworthLatestResponse;
import de.vantrex.skysens.shared.bi.api.NetworthMemberDto;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesPoint;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesResponse;
import de.vantrex.skysens.shared.bi.api.NetworthSyncState;
import de.vantrex.skysens.shared.bi.api.NetworthValues;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.api.ShareRequest;
import de.vantrex.skysens.shared.bi.api.StoredEvent;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** The networth feature through the API: projection on ingest, the three read endpoints, deletion and retention. */
class NetworthApiTest extends BiApiTestSupport {

    private static final long T0 = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli();
    private static final long HOUR = 3_600_000L;

    @MockitoBean
    NameLookup names;
    @Autowired
    NetworthRetentionJob retention;

    private final UUID member = UUID.randomUUID();
    private final UUID outsider = UUID.randomUUID();
    private final UUID profile = UUID.randomUUID();

    @BeforeEach
    void namesResolveToTheTestPlayers() {
        Map<String, CoopMember> known = new HashMap<>();
        for (UUID uuid : List.of(player, member, outsider)) {
            known.put(nameOf(uuid).toLowerCase(), new CoopMember(uuid, nameOf(uuid)));
        }
        when(names.resolve(any())).thenAnswer(call -> {
            Map<String, CoopMember> result = new LinkedHashMap<>();
            for (String name : call.<Collection<String>>getArgument(0)) {
                CoopMember found = known.get(name.toLowerCase());
                if (found != null) {
                    result.put(name, found);
                }
            }
            return result;
        });
    }

    private static String nameOf(UUID uuid) {
        return "P" + uuid.toString().substring(0, 8);
    }

    private void share(UUID owner, UUID with) throws Exception {
        mvc.perform(put(ApiPaths.coopShare(profile.toString())).header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new ShareRequest(List.of(nameOf(with))))))
                .andExpect(status().isOk());
    }

    private <T> T getJson(UUID as, String pathAndQuery, Class<T> type) throws Exception {
        String body = mvc.perform(get(pathAndQuery).header(HttpHeaders.AUTHORIZATION, bearer(as)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readValue(body, type);
    }

    private NetworthItemsResponse items(UUID as, String query) throws Exception {
        return getJson(as, ApiPaths.NETWORTH_ITEMS + "?profile=" + profile + query, NetworthItemsResponse.class);
    }

    private NetworthLatestResponse latest(UUID as, String query) throws Exception {
        return getJson(as, ApiPaths.NETWORTH_LATEST + "?profile=" + profile + query, NetworthLatestResponse.class);
    }

    private static Map<String, String> attrs(String... pairs) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private EventDto item(String op, String uid, long reading, double value, String... extra) {
        Map<String, String> attributes = attrs(extra);
        attributes.put("op", op);
        attributes.put("uid", uid);
        attributes.put("reading", Long.toString(reading));
        attributes.putIfAbsent("container", "INVENTORY");
        attributes.putIfAbsent("name", uid);
        return ev(EventTypes.NETWORTH_ITEM, "MARK", T0 + reading).key("ITEM_" + uid).amount(1).coins(value)
                .profile(profile).attributes(attributes).dto();
    }

    private EventDto marker(long seq, Long base) {
        Map<String, String> attributes = attrs("seq", Long.toString(seq));
        if (base == null) {
            attributes.put("full", "true");
        } else {
            attributes.put("base", Long.toString(base));
        }
        return ev(EventTypes.NETWORTH_READING, "MARK", T0 + seq).amount(0).coins(0).profile(profile)
                .attributes(attributes).dto();
    }

    private EventDto value(String type, String category, long at, double bo, double ib) {
        return ev(type, "SNAPSHOT", at).key(category).amount(bo).coins(ib).profile(profile).dto();
    }

    private static List<String> identities(NetworthItemsResponse response) {
        return response.items().stream().map(NetworthItemDto::identity).toList();
    }

    private static NetworthCategoryDto category(List<NetworthCategoryDto> categories, String name) {
        return categories.stream().filter(c -> c.category().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void fullListThenChangesThenAFullListDropsWhatIsGone() throws Exception {
        ingest(item("ADD", "a", 1, 10), item("ADD", "b", 1, 20), marker(1, null));
        assertThat(identities(items(player, ""))).containsExactly("b", "a");

        ingest(item("UPDATE", "a", 2, 30), item("REMOVE", "b", 2, 0), item("ADD", "c", 2, 5), marker(2, 1L));
        NetworthItemsResponse afterDiff = items(player, "");
        assertThat(identities(afterDiff)).containsExactly("a", "c");
        assertThat(afterDiff.items().getFirst().valueBo()).isEqualTo(30.0);
        assertThat(afterDiff.total()).isEqualTo(2L);

        // a half-uploaded full list keeps the old rows until its marker arrives
        ingest(item("ADD", "a", 3, 30));
        assertThat(identities(items(player, ""))).containsExactly("a", "c");
        ingest(marker(3, null));
        assertThat(identities(items(player, ""))).containsExactly("a");
        assertThat(latest(player, "").syncState()).isEqualTo(NetworthSyncState.IN_SYNC);
    }

    @Test
    void aResentBatchIsNotAppliedAgain() throws Exception {
        EventDto addA = item("ADD", "a", 1, 10);
        EventDto full = marker(1, null);
        ingest(addA, full);
        ingest(item("REMOVE", "a", 2, 0), marker(2, 1L));
        IngestResult again = ingest(addA, full);
        assertThat(again.duplicates()).isEqualTo(2);
        assertThat(items(player, "").items()).isEmpty();
        assertThat(latest(player, "").syncState()).isEqualTo(NetworthSyncState.IN_SYNC);
    }

    @Test
    void aGapMarksTheItemListOutOfSyncUntilTheNextFullList() throws Exception {
        ingest(item("ADD", "a", 1, 10), marker(1, null));
        ingest(item("ADD", "b", 3, 10), marker(3, 2L));
        NetworthLatestResponse gap = latest(player, "");
        assertThat(gap.syncState()).isEqualTo(NetworthSyncState.OUT_OF_SYNC);
        assertThat(gap.outOfSyncSince()).isEqualTo(T0 + 3);
        assertThat(identities(items(player, ""))).containsExactlyInAnyOrder("a", "b");

        ingest(item("ADD", "b", 4, 10), marker(4, null));
        assertThat(latest(player, "").syncState()).isEqualTo(NetworthSyncState.IN_SYNC);
        assertThat(identities(items(player, ""))).containsExactly("b");
    }

    @Test
    void aMalformedItemEventNeverFailsTheIngest() throws Exception {
        EventDto noUid = ev(EventTypes.NETWORTH_ITEM, "MARK", T0).key("X").amount(1).coins(1).profile(profile)
                .attributes(attrs("op", "ADD", "reading", "1")).dto();
        EventDto longContainer = item("ADD", "d", 1, 10, "container", "C".repeat(65));
        IngestResult result = ingest(item("ADD", "a", 1, 10), noUid, longContainer, item("ADD", "b", 1, 20),
                marker(1, null));
        assertThat(result.accepted()).isEqualTo(5);
        assertThat(result.rejected()).isEmpty();
        assertThat(identities(items(player, ""))).containsExactly("b", "a");
        // the stored events stay
        assertThat(getJson(player, ApiPaths.EVENTS + "?types=networth.item", EventPage.class).events()).hasSize(4);
        // the full list in which events failed is incomplete itself
        assertThat(latest(player, "").syncState()).isEqualTo(NetworthSyncState.OUT_OF_SYNC);

        ingest(item("ADD", "a", 2, 10), marker(2, null));
        assertThat(latest(player, "").syncState()).isEqualTo(NetworthSyncState.IN_SYNC);
    }

    @Test
    void latestHasTheEightNumbersPerCategoryAndTheContainers() throws Exception {
        ingest(value(EventTypes.NETWORTH_VALUE, "PURSE", T0, 1_000, 1_000),
                ev(EventTypes.NETWORTH_VALUE, "SNAPSHOT", T0).key("INVENTORY").amount(100).coins(110).profile(profile)
                        .attributes(attrs("items", "12", "unpriced", "1", "lastSeen", Long.toString(T0 - HOUR))).dto(),
                value(EventTypes.NETWORTH_VALUE_NONCOSMETIC, "INVENTORY", T0, 90, 99),
                value(EventTypes.NETWORTH_SOULBOUND, "INVENTORY", T0, 20, 22),
                value(EventTypes.NETWORTH_SOULBOUND_NONCOSMETIC, "INVENTORY", T0, 15, 16),
                ev(EventTypes.NETWORTH_CONTAINER, "SNAPSHOT", T0).key("ENDER_CHEST_3").amount(20).coins(5_000)
                        .profile(profile).attributes(attrs("readAt", Long.toString(T0 - 5), "source", "MENU")).dto(),
                // newer purse, but after "to" below
                value(EventTypes.NETWORTH_VALUE, "PURSE", T0 + HOUR, 2_000, 2_000));

        NetworthLatestResponse now = latest(player, "");
        assertThat(category(now.categories(), "PURSE").values())
                .isEqualTo(new NetworthValues(2_000, 2_000, 2_000, 2_000, 0, 0, 0, 0));
        NetworthCategoryDto inventory = category(now.categories(), "INVENTORY");
        assertThat(inventory.values()).isEqualTo(new NetworthValues(100, 110, 90, 99, 20, 22, 15, 16));
        assertThat(inventory.items()).isEqualTo(12L);
        assertThat(inventory.unpriced()).isEqualTo(1L);
        assertThat(inventory.lastSeen()).isEqualTo(T0 - HOUR);
        assertThat(inventory.readAt()).isEqualTo(T0);
        assertThat(now.totals()).isEqualTo(new NetworthValues(2_100, 2_110, 2_090, 2_099, 20, 22, 15, 16));
        assertThat(now.containers()).containsExactly(
                new NetworthContainerDto("ENDER_CHEST_3", 20L, 5_000.0, T0 - 5, "MENU", null));
        assertThat(now.member()).isEqualTo(player.toString());
        assertThat(now.members()).isNull();
        assertThat(now.syncState()).isEqualTo(NetworthSyncState.IN_SYNC);

        NetworthLatestResponse before = latest(player, "&to=" + (T0 + 1));
        assertThat(category(before.categories(), "PURSE").values().valueBo()).isEqualTo(1_000);
    }

    @Test
    void coopTotalCountsTheCoopBankOnceAndNeedsAGrant() throws Exception {
        ingest(player, value(EventTypes.NETWORTH_VALUE, "BANK_COOP", T0, 1_000, 1_000),
                value(EventTypes.NETWORTH_VALUE, "PURSE", T0, 100, 100),
                item("ADD", "a", 1, 50), marker(1, null));
        ingest(member, value(EventTypes.NETWORTH_VALUE, "BANK_COOP", T0 + 1, 1_200, 1_200),
                value(EventTypes.NETWORTH_VALUE, "PURSE", T0, 10, 10),
                item("ADD", "m", 1, 70), marker(1, null));

        // without a grant: 403 on every endpoint, and ALL is only the caller
        for (String path : List.of(ApiPaths.NETWORTH_LATEST, ApiPaths.NETWORTH_SERIES, ApiPaths.NETWORTH_ITEMS)) {
            mvc.perform(get(path + "?profile=" + profile + "&member=" + member)
                            .header(HttpHeaders.AUTHORIZATION, bearer(player)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.FORBIDDEN));
        }
        assertThat(latest(player, "&member=ALL").totals().valueBo()).isEqualTo(1_100);

        share(member, player);
        NetworthLatestResponse coop = latest(player, "&member=ALL");
        // co-op bank once (the newest reading), purses summed
        assertThat(category(coop.categories(), "BANK_COOP").values().valueBo()).isEqualTo(1_200);
        assertThat(coop.totals().valueBo()).isEqualTo(1_200 + 110);
        assertThat(coop.member()).isEqualTo("ALL");
        assertThat(coop.sharingMembers()).isEqualTo(2);
        assertThat(coop.memberCount()).isNull();
        assertThat(coop.members()).extracting(NetworthMemberDto::member)
                .containsExactly(player.toString(), member.toString());
        assertThat(coop.members()).extracting(m -> m.totals().valueBo()).containsExactly(1_100.0, 1_210.0);
        assertThat(coop.members().get(1).name()).isEqualTo(nameOf(member));

        NetworthItemsResponse coopItems = items(player, "&member=ALL");
        assertThat(coopItems.items()).extracting(NetworthItemDto::identity, NetworthItemDto::owner)
                .containsExactly(tuple("m", member.toString()),
                        tuple("a", player.toString()));
        assertThat(items(player, "&member=" + member).items()).extracting(NetworthItemDto::owner).containsOnlyNulls();
        // not reciprocal: the member still can't see the owner
        mvc.perform(get(ApiPaths.NETWORTH_ITEMS + "?profile=" + profile + "&member=" + player)
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isForbidden());
        // an outsider's ALL is only themselves
        assertThat(latest(outsider, "&member=ALL").categories()).isEmpty();
    }

    @Test
    void seriesCarriesTheStateForward() throws Exception {
        ingest(value(EventTypes.NETWORTH_VALUE, "PURSE", T0, 100, 100),
                value(EventTypes.NETWORTH_VALUE, "SACKS", T0, 50, 60),
                value(EventTypes.NETWORTH_VALUE, "PURSE", T0 + 2 * HOUR, 200, 200),
                value(EventTypes.NETWORTH_VALUE, "PURSE", T0 + 2 * HOUR + 60_000, 250, 250),
                value(EventTypes.NETWORTH_VALUE, "SACKS", T0 + 5 * HOUR, 70, 80));
        NetworthSeriesResponse series = getJson(player, ApiPaths.NETWORTH_SERIES + "?profile=" + profile + "&from="
                + (T0 + HOUR) + "&bucket=HOUR", NetworthSeriesResponse.class);
        assertThat(series.bucket()).isEqualTo(SeriesBucket.HOUR.name());
        assertThat(series.points()).extracting(NetworthSeriesPoint::bucketStart)
                .containsExactly(T0 + HOUR, T0 + 2 * HOUR, T0 + 5 * HOUR);
        List<NetworthSeriesPoint> points = series.points();
        // the bucket of "from" carries the readings from before it
        assertThat(category(points.get(0).categories(), "PURSE").values().valueBo()).isEqualTo(100);
        // the newest reading of the bucket; the sacks are carried forward
        assertThat(category(points.get(1).categories(), "PURSE").values().valueBo()).isEqualTo(250);
        assertThat(category(points.get(1).categories(), "SACKS").values().valueIb()).isEqualTo(60);
        assertThat(category(points.get(2).categories(), "PURSE").values().valueBo()).isEqualTo(250);
        assertThat(category(points.get(2).categories(), "SACKS").values().valueIb()).isEqualTo(80);
        assertThat(category(points.get(2).categories(), "SACKS").readAt()).isEqualTo(T0 + 5 * HOUR);

        // buckets in a time zone, no from: no carried point
        NetworthSeriesResponse daily = getJson(player, ApiPaths.NETWORTH_SERIES + "?profile=" + profile
                + "&bucket=DAY&tz=Europe/Berlin", NetworthSeriesResponse.class);
        assertThat(daily.points()).extracting(NetworthSeriesPoint::bucketStart).containsExactly(TimeBuckets
                .bucketStart(Instant.ofEpochMilli(T0), SeriesBucket.DAY, ZoneId.of("Europe/Berlin")));
        assertThat(daily.timeZone()).isEqualTo("Europe/Berlin");
    }

    @Test
    void itemsAreSortedFilteredAndPaged() throws Exception {
        ingest(item("ADD", "cheapBo", 1, 100, "ib", "900"),
                item("ADD", "skinned", 1, 500, "ib", "500", "nc", "300", "ncib", "300", "sbv", "100", "sbib", "100"),
                item("ADD", "soulbound", 1, 400, "sb", "true"),
                item("ADD", "chest", 1, 50, "container", "ENDER_CHEST_1"),
                item("ADD", "mystery", 1, 0, "unpriced", "true", "name", "Mystery"),
                marker(1, null));

        NetworthItemsResponse bo = items(player, "");
        assertThat(identities(bo)).containsExactly("skinned", "soulbound", "cheapBo", "chest");
        assertThat(bo.total()).isEqualTo(4L);
        assertThat(bo.unpriced()).extracting(NetworthItemDto::identity).containsExactly("mystery");

        assertThat(identities(items(player, "&mode=ib"))).containsExactly("cheapBo", "skinned", "soulbound", "chest");
        assertThat(identities(items(player, "&nonCosmetic=true")))
                .containsExactly("soulbound", "skinned", "cheapBo", "chest");
        // soulbound items left out, the soulbound portion subtracted: skinned 500 - 100 = 400 > cheapBo 100
        NetworthItemsResponse noSoulbound = items(player, "&noSoulbound=true");
        assertThat(identities(noSoulbound)).containsExactly("skinned", "cheapBo", "chest");
        assertThat(noSoulbound.total()).isEqualTo(3L);
        // non-cosmetic and no soulbound: 300 - 100 * 300 / 500 = 240
        assertThat(identities(items(player, "&nonCosmetic=true&noSoulbound=true&mode=BO")))
                .containsExactly("skinned", "cheapBo", "chest");

        assertThat(identities(items(player, "&container=ENDER_CHEST_1"))).containsExactly("chest");
        NetworthItemsResponse page = items(player, "&limit=2&offset=1");
        assertThat(identities(page)).containsExactly("soulbound", "cheapBo");
        assertThat(page.total()).isEqualTo(4L);

        NetworthItemDto skinned = bo.items().getFirst();
        assertThat(skinned).isEqualTo(new NetworthItemDto("skinned", "ITEM_skinned", "skinned", "INVENTORY", 1L, 500.0,
                500.0, 300.0, 300.0, 100.0, 100.0, false, false, false, null, null));
    }

    @Test
    void badParametersAreRejected() throws Exception {
        for (String query : List.of("", "?profile=unknown", "?profile=" + profile + "&mode=SELL",
                "?profile=" + profile + "&limit=501", "?profile=" + profile + "&offset=-1",
                "?profile=" + profile + "&container=a%20b", "?profile=" + profile + "&noSoulbound=maybe")) {
            mvc.perform(get(ApiPaths.NETWORTH_ITEMS + query).header(HttpHeaders.AUTHORIZATION, bearer()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
        mvc.perform(get(ApiPaths.NETWORTH_SERIES + "?profile=" + profile + "&from=10&to=5")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ApiPaths.NETWORTH_LATEST + "?profile=" + profile)).andExpect(status().isUnauthorized());
    }

    @Test
    void deletingMyDataClearsTheItemSetAndSyncState() throws Exception {
        UUID other = UUID.randomUUID();
        ingest(item("ADD", "a", 1, 10), marker(1, 5L));
        ingest(ev(EventTypes.NETWORTH_ITEM, "MARK", T0).key("X").amount(1).coins(1).profile(other)
                .attributes(attrs("op", "ADD", "uid", "o", "reading", "1")).dto());
        assertThat(latest(player, "").syncState()).isEqualTo(NetworthSyncState.OUT_OF_SYNC);

        mvc.perform(delete(ApiPaths.ME_DATA + "?profile=" + profile).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk());
        assertThat(items(player, "").items()).isEmpty();
        assertThat(latest(player, "").syncState()).isEqualTo(NetworthSyncState.IN_SYNC);
        // the other profile stays until everything is deleted
        assertThat(getJson(player, ApiPaths.NETWORTH_ITEMS + "?profile=" + other, NetworthItemsResponse.class)
                .items()).hasSize(1);
        mvc.perform(delete(ApiPaths.ME_DATA).header(HttpHeaders.AUTHORIZATION, bearer())).andExpect(status().isOk());
        assertThat(getJson(player, ApiPaths.NETWORTH_ITEMS + "?profile=" + other, NetworthItemsResponse.class)
                .items()).isEmpty();
    }

    @Test
    void itemEventsOlderThan90DaysArePrunedTheRestStays() throws Exception {
        long now = clock.instant().toEpochMilli();
        long old = clock.instant().minus(Duration.ofDays(91)).toEpochMilli();
        long recent = clock.instant().minus(Duration.ofDays(89)).toEpochMilli();
        ingest(ev(EventTypes.NETWORTH_ITEM, "MARK", old).key("A").amount(1).coins(1).profile(profile)
                        .attributes(attrs("op", "ADD", "uid", "a", "reading", "1")).dto(),
                ev(EventTypes.NETWORTH_READING, "MARK", old).profile(profile)
                        .attributes(attrs("seq", "1", "full", "true")).dto(),
                value(EventTypes.NETWORTH_VALUE, "PURSE", old, 1, 1),
                ev(EventTypes.NETWORTH_CONTAINER, "SNAPSHOT", old).key("ENDER_CHEST_1").amount(1).coins(1)
                        .profile(profile).dto(),
                ev(EventTypes.NETWORTH_ITEM, "MARK", recent).key("B").amount(1).coins(1).profile(profile)
                        .attributes(attrs("op", "ADD", "uid", "b", "reading", "2")).dto(),
                ev(EventTypes.NETWORTH_READING, "MARK", recent).profile(profile)
                        .attributes(attrs("seq", "2", "base", "1")).dto(),
                ev("coins.purse", "SNAPSHOT", old).amount(5).profile(profile).dto());

        retention.prune();

        List<StoredEvent> left = getJson(player, ApiPaths.EVENTS + "?profile=" + profile + "&to=" + (now + HOUR),
                EventPage.class).events();
        assertThat(left).extracting(e -> e.event().type()).containsExactlyInAnyOrder(EventTypes.NETWORTH_VALUE,
                EventTypes.NETWORTH_CONTAINER, EventTypes.NETWORTH_ITEM, EventTypes.NETWORTH_READING, "coins.purse");
        assertThat(left).filteredOn(e -> e.event().type().equals(EventTypes.NETWORTH_ITEM))
                .extracting(e -> e.event().occurredAt()).containsExactly(recent);
        // the projection is the current state: never pruned by age
        assertThat(identities(items(player, ""))).containsExactlyInAnyOrder("a", "b");
    }
}
