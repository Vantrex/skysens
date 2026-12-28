package de.vantrex.skysens.client.features.chatfilter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DropFeedTest {

    private static final long DURATION = 5_000;

    private final DropFeed<String> feed = new DropFeed<>();

    private void add(String id, long now) {
        this.feed.add(id, null, id, 1, 10, now, DURATION);
    }

    private void proc(String id, long amount, long now) {
        this.feed.addProc("PRISTINE!", id, id, amount, amount * 10, now, DURATION);
    }

    private List<Long> amounts(long now) {
        return this.feed.lines(now, DURATION).stream().map(line -> line.tally().amount()).toList();
    }

    private List<String> ids(long now) {
        return this.feed.lines(now, DURATION).stream().map(DropFeed.Line::key).toList();
    }

    @Test
    void sameItemAddsUpKeepsItsPlaceAndRestartsItsTimer() {
        this.feed.add("A", null, "A", 21, 100, 0, DURATION);
        add("B", 1_000);
        this.feed.add("A", null, "A", 42, 200, 4_000, DURATION);

        assertEquals(List.of("A", "B"), ids(4_000));
        assertEquals(new DropTally<>("A", 63, 300), this.feed.lines(4_000, DURATION).getFirst().tally());
        assertEquals(List.of("A"), ids(8_999));
        assertEquals(List.of(), ids(9_000));
    }

    @Test
    void anExpiredItemStartsOver() {
        this.feed.add("A", null, "A", 5, 50, 0, DURATION);
        this.feed.add("A", null, "A", 2, 20, DURATION, DURATION);

        assertEquals(new DropTally<>("A", 2, 20), this.feed.lines(DURATION, DURATION).getFirst().tally());
    }

    @Test
    void aFullFeedReplacesTheLineWithTheOldestLastDrop() {
        for (int i = 0; i < DropFeed.MAX_LINES; i++) {
            add("item" + i, i);
        }
        add("item0", 100);
        add("new", 200);

        assertEquals(List.of("item0", "new", "item2", "item3", "item4"), ids(200));
    }

    @Test
    void everyProcHasItsOwnLineAndTimerNewestFirst() {
        proc("A", 21, 0);
        proc("A", 40, 1_000);

        assertEquals(List.of(40L, 21L), amounts(1_000));
        assertEquals(new DropTally<>("A", 40, 400), this.feed.lines(1_000, DURATION).getFirst().tally());
        assertEquals("PRISTINE!", this.feed.lines(1_000, DURATION).getFirst().prefix());
        assertEquals(List.of(40L), amounts(DURATION));
        assertEquals(List.of(), amounts(DURATION + 1_000));
    }

    @Test
    void aSixthProcPushesOutTheOldest() {
        for (int i = 1; i <= DropFeed.MAX_LINES + 1; i++) {
            proc("A", i, i);
        }

        assertEquals(List.of(6L, 5L, 4L, 3L, 2L), amounts(10));
    }

    @Test
    void procsAndOtherDropsOfTheSameItemStayApart() {
        proc("A", 30, 0);
        add("A", 1);
        proc("A", 40, 2);
        add("A", 3);

        assertEquals(List.of(2L, 40L, 30L), amounts(3));
    }

    @Test
    void theTwoBlocksDontPushEachOtherOut() {
        for (int i = 0; i < DropFeed.MAX_LINES; i++) {
            add("item" + i, i);
            proc("proc" + i, 1, i);
        }
        assertEquals(List.of("item0", "item1", "item2", "item3", "item4",
                "proc4", "proc3", "proc2", "proc1", "proc0"), ids(10));

        proc("proc5", 1, 20);
        assertEquals(List.of("item0", "item1", "item2", "item3", "item4",
                "proc5", "proc4", "proc3", "proc2", "proc1"), ids(20));

        add("new", 30);
        assertEquals(List.of("new", "item1", "item2", "item3", "item4",
                "proc5", "proc4", "proc3", "proc2", "proc1"), ids(30));
    }

    @Test
    void pristineAndCompactProcsShareOneBlock() {
        proc("A", 30, 0);
        for (int i = 1; i <= DropFeed.MAX_LINES; i++) {
            this.feed.addProc("COMPACT!", "B", "B", 1, 10, i, DURATION);
        }

        assertEquals(List.of("B", "B", "B", "B", "B"), ids(10));
        assertEquals("COMPACT!", this.feed.lines(10, DURATION).getFirst().prefix());
    }

    @Test
    void clearEmptiesBothBlocks() {
        add("A", 0);
        proc("A", 1, 0);
        this.feed.clear();

        assertEquals(List.of(), ids(0));
    }

}
