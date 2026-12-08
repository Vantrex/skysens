package de.vantrex.skysens.client.bi.networth;

import de.vantrex.skysens.client.bi.networth.NetworthReading.CategoryState;
import de.vantrex.skysens.client.bi.networth.NetworthReading.ContainerState;
import de.vantrex.skysens.client.bi.networth.NetworthReading.ItemState;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventSources;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link NetworthDiff}: full list, changes, seq/base, the item and category thresholds, event shape. */
class NetworthDiffTest {

    private static final long T0 = 1_765_000_000_000L;
    private static final String ORIGIN = "https://backend.example";

    private static ItemState item(String uid, String container, long count, double bo) {
        return new ItemState(uid, "HYPERION", container, "Hyperion", count, bo, bo * 1.1, bo, bo * 1.1, 0, 0, false,
                false, false, null);
    }

    private static NetworthReading reading(ItemState... items) {
        final Map<String, ItemState> map = new LinkedHashMap<>();
        double total = 0;
        for (final ItemState item : items) {
            map.put(item.uid(), item);
            total += item.bo();
        }
        final CategoryState inventory = new CategoryState(NetworthCategories.INVENTORY, total, total * 1.1, total,
                total * 1.1, 0, 0, 0, 0, items.length, 0, T0 - 5_000);
        return new NetworthReading(map, Map.of(NetworthCategories.INVENTORY, inventory),
                List.of(new ContainerState("INVENTORY", items.length, total, T0 - 5_000, "INVENTORY", "h" + items.length)),
                total, total * 1.1, 0);
    }

    private static List<NetworthDiff.Draft> ofType(NetworthDiff.Plan plan, String type) {
        return plan.events().stream().filter(e -> e.type().equals(type)).toList();
    }

    private static NetworthDiff.Draft marker(NetworthDiff.Plan plan) {
        final List<NetworthDiff.Draft> markers = ofType(plan, EventTypes.NETWORTH_READING);
        assertEquals(1, markers.size());
        assertEquals(plan.events().getLast(), markers.getFirst(), "the marker closes the reading");
        return markers.getFirst();
    }

    @Test
    void firstReadingIsAFullListWithAFreshSeq() {
        final NetworthDiff.Plan plan = NetworthDiff.plan(SentState.empty(),
                reading(item("u:a", "INVENTORY", 1, 1_000_000), item("u:b", "INVENTORY", 1, 5)), true, T0, ORIGIN, 0);
        assertTrue(plan.full());
        final NetworthDiff.Draft marker = marker(plan);
        final String seq = Long.toString(T0 / 1000);
        assertEquals(seq, marker.attributes().get(AttributeKeys.NW_SEQ));
        assertEquals("true", marker.attributes().get(AttributeKeys.NW_FULL));
        assertNull(marker.attributes().get(AttributeKeys.NW_BASE));
        final List<NetworthDiff.Draft> items = ofType(plan, EventTypes.NETWORTH_ITEM);
        assertEquals(2, items.size());
        for (final NetworthDiff.Draft item : items) {
            assertEquals("ADD", item.attributes().get(AttributeKeys.NW_OP));
            assertEquals(seq, item.attributes().get(AttributeKeys.NW_READING), "every item of a full list has its seq");
        }
        assertEquals(T0 / 1000, plan.next().seq());
        assertEquals(T0, plan.next().lastFullAt());
        assertEquals(ORIGIN, plan.next().origin());
        assertEquals(2, plan.next().items().size());
    }

    @Test
    void changesContinueTheSeqWithBase() {
        final SentState sent = NetworthDiff.plan(SentState.empty(),
                reading(item("u:a", "INVENTORY", 1, 1_000_000), item("u:b", "ENDER_CHEST_1", 1, 50_000)),
                true, T0, ORIGIN, 0).next();
        final long seq = sent.seq();
        // a moved to the ender chest, b gone, c new
        final NetworthDiff.Plan plan = NetworthDiff.plan(sent,
                reading(item("u:a", "ENDER_CHEST_1", 1, 1_000_000), item("u:c", "INVENTORY", 1, 10)),
                true, T0 + 60_000, ORIGIN, 0);
        assertFalse(plan.full());
        final NetworthDiff.Draft marker = marker(plan);
        assertEquals(Long.toString(seq + 1), marker.attributes().get(AttributeKeys.NW_SEQ));
        assertEquals(Long.toString(seq), marker.attributes().get(AttributeKeys.NW_BASE));
        assertNull(marker.attributes().get(AttributeKeys.NW_FULL));
        assertEquals("3", marker.attributes().get(AttributeKeys.NW_CHANGES));
        final Map<String, String> ops = new LinkedHashMap<>();
        for (final NetworthDiff.Draft item : ofType(plan, EventTypes.NETWORTH_ITEM)) {
            ops.put(item.attributes().get(AttributeKeys.NW_UID), item.attributes().get(AttributeKeys.NW_OP));
            assertEquals(Long.toString(seq + 1), item.attributes().get(AttributeKeys.NW_READING));
        }
        assertEquals(Map.of("u:a", "UPDATE", "u:b", "REMOVE", "u:c", "ADD"), ops);
        assertEquals(seq + 1, plan.next().seq());
        assertEquals(T0, plan.next().lastFullAt());
    }

    @Test
    void noChangeSendsNoMarkerAndKeepsTheSeq() {
        final SentState sent = NetworthDiff.plan(SentState.empty(), reading(item("u:a", "INVENTORY", 1, 1_000_000)),
                true, T0, ORIGIN, 0).next();
        final NetworthDiff.Plan plan = NetworthDiff.plan(sent, reading(item("u:a", "INVENTORY", 1, 1_000_000)),
                true, T0 + 60_000, ORIGIN, 0);
        assertTrue(plan.events().isEmpty(), plan.events().toString());
        assertEquals(sent.seq(), plan.next().seq());
    }

    @Test
    void aReadingWithOnlyCategoryChangesStillEndsWithAMarker() {
        final SentState sent = NetworthDiff.plan(SentState.empty(), reading(item("u:a", "INVENTORY", 1, 1_000_000)),
                true, T0, ORIGIN, 0).next();
        // +4 %: no item UPDATE, but the category moved by more than 0.5 %
        final NetworthDiff.Plan plan = NetworthDiff.plan(sent, reading(item("u:a", "INVENTORY", 1, 1_040_000)),
                true, T0 + 60_000, ORIGIN, 0);
        assertTrue(ofType(plan, EventTypes.NETWORTH_ITEM).isEmpty());
        assertEquals(4, ofType(plan, EventTypes.NETWORTH_VALUE).size() + ofType(plan, EventTypes.NETWORTH_SOULBOUND).size()
                + ofType(plan, EventTypes.NETWORTH_VALUE_NONCOSMETIC).size()
                + ofType(plan, EventTypes.NETWORTH_SOULBOUND_NONCOSMETIC).size());
        final NetworthDiff.Draft marker = marker(plan);
        assertEquals("0", marker.attributes().get(AttributeKeys.NW_CHANGES));
        assertEquals(Long.toString(sent.seq()), marker.attributes().get(AttributeKeys.NW_BASE));
        assertEquals(Long.toString(sent.seq() + 1), ofType(plan, EventTypes.NETWORTH_VALUE).getFirst().attributes()
                .get(AttributeKeys.NW_READING));
        assertEquals(sent.seq() + 1, plan.next().seq());
    }

    @Test
    void aFullListResendsCategoriesAndContainers() {
        final SentState sent = NetworthDiff.plan(SentState.empty(), reading(item("u:a", "INVENTORY", 1, 1_000_000)),
                true, T0, ORIGIN, 0).next();
        // nothing changed, but another backend: it needs everything
        final NetworthDiff.Plan plan = NetworthDiff.plan(sent, reading(item("u:a", "INVENTORY", 1, 1_000_000)),
                true, T0 + 60_000, "https://other.example", 0);
        assertTrue(plan.full());
        assertEquals(1, ofType(plan, EventTypes.NETWORTH_ITEM).size());
        assertEquals(1, ofType(plan, EventTypes.NETWORTH_VALUE).size());
        assertEquals(1, ofType(plan, EventTypes.NETWORTH_SOULBOUND_NONCOSMETIC).size());
        assertEquals(1, ofType(plan, EventTypes.NETWORTH_CONTAINER).size());
        assertEquals("true", marker(plan).attributes().get(AttributeKeys.NW_FULL));
        assertEquals("https://other.example", plan.next().origin());
    }

    @Test
    void valueUpdatesNeedFivePercentAndTenThousand() {
        final SentState sent = NetworthDiff.plan(SentState.empty(),
                reading(item("u:big", "INVENTORY", 1, 1_000_000), item("u:small", "INVENTORY", 1, 100_000)),
                true, T0, ORIGIN, 0).next();
        // big: +4 % (40k) -> no; small: +20 % (20k) -> yes
        NetworthDiff.Plan plan = NetworthDiff.plan(sent,
                reading(item("u:big", "INVENTORY", 1, 1_040_000), item("u:small", "INVENTORY", 1, 120_000)),
                true, T0 + 60_000, ORIGIN, 0);
        assertEquals(List.of("u:small"), ofType(plan, EventTypes.NETWORTH_ITEM).stream()
                .map(d -> d.attributes().get(AttributeKeys.NW_UID)).toList());
        // drift adds up against the last *sent* value: big +6 % in total now
        plan = NetworthDiff.plan(plan.next(),
                reading(item("u:big", "INVENTORY", 1, 1_060_000), item("u:small", "INVENTORY", 1, 120_000)),
                true, T0 + 120_000, ORIGIN, 0);
        assertEquals(List.of("u:big"), ofType(plan, EventTypes.NETWORTH_ITEM).stream()
                .map(d -> d.attributes().get(AttributeKeys.NW_UID)).toList());
        // tiny item: +100 % but only 5 coins -> no; a count change always
        assertFalse(NetworthDiff.changed(item("u:x", "INVENTORY", 1, 5), item("u:x", "INVENTORY", 1, 10)));
        assertTrue(NetworthDiff.changed(item("u:x", "INVENTORY", 1, 5), item("u:x", "INVENTORY", 2, 5)));
    }

    @Test
    void fullListTriggers() {
        final SentState sent = NetworthDiff.plan(SentState.empty(), reading(item("u:a", "INVENTORY", 1, 1)), true, T0,
                ORIGIN, 0).next();
        assertFalse(NetworthDiff.needsFull(sent, T0 + 1, ORIGIN, 0));
        assertTrue(NetworthDiff.needsFull(sent, T0 + 1, "https://other.example", 0), "another backend");
        assertTrue(NetworthDiff.needsFull(sent, T0 + 1, ORIGIN, T0 + 1), "queue segments dropped after the full list");
        assertFalse(NetworthDiff.needsFull(sent, T0 + 1, ORIGIN, T0 - 1), "a gap the full list already covers");
        assertTrue(NetworthDiff.needsFull(sent, T0 + NetworthDiff.FULL_LIST_MS, ORIGIN, 0), "every 7 days");

        // a full list sent because of a gap noticed after the reading was taken covers that gap
        final NetworthDiff.Plan afterGap = NetworthDiff.plan(sent, reading(item("u:a", "INVENTORY", 1, 1)), true,
                T0 + 10, ORIGIN, T0 + 20);
        assertTrue(afterGap.full());
        assertFalse(NetworthDiff.needsFull(afterGap.next(), T0 + 30, ORIGIN, T0 + 20));
    }

    @Test
    void noItemListWithoutContainers() {
        final NetworthDiff.Plan plan = NetworthDiff.plan(SentState.empty(), reading(), false, T0, ORIGIN, 0);
        assertTrue(ofType(plan, EventTypes.NETWORTH_ITEM).isEmpty());
        assertTrue(ofType(plan, EventTypes.NETWORTH_READING).isEmpty());
        assertEquals(0, plan.next().seq());
    }

    @Test
    void categoryRule() {
        final CategoryState base = new CategoryState("INVENTORY", 10_000_000, 11_000_000, 9_000_000, 9_900_000,
                1_000, 1_000, 0, 0, 10, 0, T0);
        final SentState.SentCategory sent = new SentState.SentCategory(base, T0);
        assertTrue(NetworthDiff.categoryDue(null, base, T0));
        assertFalse(NetworthDiff.categoryDue(sent, base, T0 + 1));
        // +40k on 10M = 0.4 %: not yet
        assertFalse(NetworthDiff.categoryDue(sent, withValue(base, 10_040_000), T0 + 1));
        // +60k = 0.6 %
        assertTrue(NetworthDiff.categoryDue(sent, withValue(base, 10_060_000), T0 + 1));
        // 100k on a huge category is enough
        final CategoryState huge = withValue(base, 10_000_000_000.0);
        assertTrue(NetworthDiff.categoryDue(new SentState.SentCategory(huge, T0), withValue(base, 10_000_100_000.0),
                T0 + 1));
        // the soulbound part alone moving counts too
        final CategoryState soulbound = new CategoryState("INVENTORY", 10_000_000, 11_000_000, 9_000_000, 9_900_000,
                200_000, 200_000, 0, 0, 10, 0, T0);
        assertTrue(NetworthDiff.categoryDue(sent, soulbound, T0 + 1));
        assertTrue(NetworthDiff.categoryDue(sent, base, T0 + NetworthDiff.CATEGORY_INTERVAL_MS), "every 6 hours");
    }

    private static CategoryState withValue(CategoryState c, double value) {
        return new CategoryState(c.category(), value, c.valueIb(), c.ncBo(), c.ncIb(), c.sbBo(), c.sbIb(), c.ncSbBo(),
                c.ncSbIb(), c.items(), c.unpriced(), c.lastSeen());
    }

    @Test
    void categoriesSendAllFourTypesPurseOnlyTheValueAndAGoneCategoryOnceAsZero() {
        final CategoryState inventory = new CategoryState(NetworthCategories.INVENTORY, 100, 110, 90, 99, 10, 11, 9, 9,
                3, 1, T0 - 1_000);
        final CategoryState purse = new CategoryState(NetworthCategories.PURSE, 5_000, 5_000, 5_000, 5_000, 0, 0, 0, 0,
                0, 0, T0 - 2_000);
        final NetworthReading reading = new NetworthReading(Map.of(), new LinkedHashMap<>(Map.of(
                NetworthCategories.INVENTORY, inventory, NetworthCategories.PURSE, purse)), List.of(), 0, 0, 0);
        final NetworthDiff.Plan plan = NetworthDiff.plan(SentState.empty(), reading, false, T0, ORIGIN, 0);
        assertEquals(4, plan.events().stream().filter(e -> NetworthCategories.INVENTORY.equals(e.key())).count());
        final List<NetworthDiff.Draft> purseEvents = plan.events().stream()
                .filter(e -> NetworthCategories.PURSE.equals(e.key())).toList();
        assertEquals(1, purseEvents.size());
        assertEquals(EventTypes.NETWORTH_VALUE, purseEvents.getFirst().type());
        final NetworthDiff.Draft value = plan.events().stream()
                .filter(e -> e.type().equals(EventTypes.NETWORTH_VALUE) && NetworthCategories.INVENTORY.equals(e.key()))
                .findFirst().orElseThrow();
        assertEquals(100.0, value.amount());
        assertEquals(110.0, value.coins());
        assertEquals("3", value.attributes().get(AttributeKeys.NW_ITEMS));
        assertEquals("1", value.attributes().get(AttributeKeys.UNPRICED));
        assertEquals(Long.toString(T0 - 1_000), value.attributes().get(AttributeKeys.NW_LAST_SEEN));

        final NetworthReading empty = new NetworthReading(Map.of(), Map.of(NetworthCategories.PURSE, purse), List.of(),
                0, 0, 0);
        final NetworthDiff.Plan gone = NetworthDiff.plan(plan.next(), empty, false, T0 + 60_000, ORIGIN, 0);
        final List<NetworthDiff.Draft> zeros = gone.events().stream()
                .filter(e -> NetworthCategories.INVENTORY.equals(e.key())).toList();
        assertEquals(4, zeros.size());
        assertTrue(zeros.stream().allMatch(e -> e.amount() == 0 && e.coins() == 0));
        assertFalse(gone.next().categories().containsKey(NetworthCategories.INVENTORY));
        assertTrue(NetworthDiff.plan(gone.next(), empty, false, T0 + 120_000, ORIGIN, 0).events().isEmpty());
    }

    @Test
    void containersOnChangeOrHourly() {
        final ContainerState c = new ContainerState("ENDER_CHEST_1", 3, 1_000, T0, "MENU", "h1");
        final SentState.SentContainer sent = new SentState.SentContainer("h1", T0, T0);
        assertTrue(NetworthDiff.containerDue(null, c, T0));
        assertFalse(NetworthDiff.containerDue(sent, c, T0 + 2 * NetworthDiff.CONTAINER_INTERVAL_MS), "not read again");
        final ContainerState seenAgain = new ContainerState("ENDER_CHEST_1", 3, 1_000, T0 + 60_000, "MENU", "h1");
        assertFalse(NetworthDiff.containerDue(sent, seenAgain, T0 + 60_000));
        assertTrue(NetworthDiff.containerDue(sent, seenAgain, T0 + NetworthDiff.CONTAINER_INTERVAL_MS));
        final ContainerState changed = new ContainerState("ENDER_CHEST_1", 4, 1_000, T0 + 60_000, "MENU", "h2");
        assertTrue(NetworthDiff.containerDue(sent, changed, T0 + 60_000));
    }

    @Test
    void itemEventsMatchTheBackendContract() {
        final ItemState cosmetic = new ItemState("u:c", "DIVAN_HELMET_SKIN", "WARDROBE_1", "x".repeat(400), 1, 5e9,
                5.5e9, 0, 0, 0, 0, false, true, false, null);
        final ItemState pet = new ItemState("u:p", "ENDER_DRAGON;4", "PETS_1", "[Lvl 100] Ender Dragon", 1, 600e6,
                650e6, 600e6, 650e6, 1_234.5, 1_300, false, false, false, 100);
        final ItemState soulbound = new ItemState("s:12345678|SOME_ITEM|abcdef01", "SOME_ITEM", "INVENTORY", "Thing", 3,
                0, 0, 0, 0, 0, 0, true, false, true, null);
        final NetworthDiff.Plan plan = NetworthDiff.plan(SentState.empty(), reading(cosmetic, pet, soulbound), true, T0,
                ORIGIN, 0);
        final Map<String, Map<String, String>> byUid = new LinkedHashMap<>();
        for (final NetworthDiff.Draft draft : plan.events()) {
            // every event passes the shared validator (the backend's ingest check)
            final EventDto dto = new EventDto(UUID.randomUUID().toString(), draft.type(), draft.kind().name(), T0,
                    null, UUID.randomUUID().toString(), UUID.randomUUID().toString(), null, null, draft.key(),
                    draft.amount(), draft.coins(), EventSources.SKYSENS,
                    draft.attributes().isEmpty() ? null : draft.attributes());
            assertTrue(EventValidator.validate(dto).isEmpty(), draft + " " + EventValidator.validate(dto));
            if (draft.type().equals(EventTypes.NETWORTH_ITEM)) {
                assertTrue(draft.attributes().size() <= 14, draft.toString());
                byUid.put(draft.attributes().get(AttributeKeys.NW_UID), draft.attributes());
            }
        }
        final Map<String, String> c = byUid.get("u:c");
        assertEquals("0", c.get(AttributeKeys.NW_NON_COSMETIC), "a cosmetic item's non-cosmetic value is sent as 0");
        assertEquals("0", c.get(AttributeKeys.NW_NON_COSMETIC_INSTA_BUY));
        assertEquals("true", c.get(AttributeKeys.NW_COSMETIC));
        assertEquals("5500000000", c.get(AttributeKeys.NW_INSTA_BUY), "plain numbers, no exponent");
        assertEquals(256, c.get(AttributeKeys.NW_NAME).length());
        final Map<String, String> p = byUid.get("u:p");
        assertEquals("100", p.get(AttributeKeys.NW_LEVEL));
        assertEquals("1234.5", p.get(AttributeKeys.NW_SOULBOUND_VALUE));
        assertEquals("1300", p.get(AttributeKeys.NW_SOULBOUND_INSTA_BUY));
        assertNull(p.get(AttributeKeys.NW_SOULBOUND));
        final Map<String, String> s = byUid.get("s:12345678|SOME_ITEM|abcdef01");
        assertEquals("true", s.get(AttributeKeys.NW_SOULBOUND));
        assertEquals("true", s.get(AttributeKeys.UNPRICED));
        assertNull(s.get(AttributeKeys.NW_SOULBOUND_VALUE));
        // integer attributes are plain longs (the backend parses them with Long.parseLong)
        for (final Map<String, String> attributes : byUid.values()) {
            Long.parseLong(attributes.get(AttributeKeys.NW_READING));
        }
    }

    @Test
    void sentStateFileRoundTrip(@TempDir Path dir) throws Exception {
        final NetworthDiff.Plan plan = NetworthDiff.plan(SentState.empty(),
                reading(item("u:a", "INVENTORY", 2, 1_000_000)), true, T0, ORIGIN, 0);
        final Path file = dir.resolve("profile" + SentStateFile.SUFFIX);
        SentStateFile.write(file, plan.next());
        final SentState read = SentStateFile.read(file);
        assertEquals(plan.next(), read);
        assertTrue(NetworthDiff.plan(read, reading(item("u:a", "INVENTORY", 2, 1_000_000)), true, T0 + 60_000, ORIGIN, 0)
                .events().stream().noneMatch(e -> e.type().equals(EventTypes.NETWORTH_ITEM)));

        java.nio.file.Files.writeString(file, "not gzip");
        assertEquals(SentState.empty(), SentStateFile.read(file));
        assertFalse(java.nio.file.Files.exists(file), "a damaged file is moved aside");
    }
}
