package de.vantrex.skysens.client.features.chatfilter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DropFeedTest {

    private static final long DURATION = 5_000;

    private final DropFeed<String> feed = new DropFeed<>();

    private void add(String id, long now) {
        this.feed.add(id, id, 1, 10, now, DURATION);
    }

    private List<String> ids(long now) {
        return this.feed.lines(now, DURATION).stream().map(DropFeed.Line::id).toList();
    }

    @Test
    void sameItemAddsUpKeepsItsPlaceAndRestartsItsTimer() {
        this.feed.add("A", "A", 21, 100, 0, DURATION);
        add("B", 1_000);
        this.feed.add("A", "A", 42, 200, 4_000, DURATION);

        assertEquals(List.of("A", "B"), ids(4_000));
        assertEquals(new DropTally<>("A", 63, 300), this.feed.lines(4_000, DURATION).getFirst().tally());
        assertEquals(List.of("A"), ids(8_999));
        assertEquals(List.of(), ids(9_000));
    }

    @Test
    void anExpiredItemStartsOver() {
        this.feed.add("A", "A", 5, 50, 0, DURATION);
        this.feed.add("A", "A", 2, 20, DURATION, DURATION);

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

}
