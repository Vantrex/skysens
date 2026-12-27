package de.vantrex.skysens.client.notification;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MessageQueueTest {

    private final MessageQueue<String> queue = new MessageQueue<>();

    @Test
    void aWaitingMessageIsShownAfterTheCurrentOne() {
        this.queue.show("first", 3_000, false, 0);
        this.queue.show("second", 3_000, false, 0);

        assertEquals("first", this.queue.current(2_999));
        assertEquals("second", this.queue.current(3_000));
        assertNull(this.queue.current(6_000));
    }

    @Test
    void messagesThatWaitedTooLongAreSkipped() {
        this.queue.show("first", 6_000, false, 0);
        this.queue.show("stale", 1_000, false, 0);
        this.queue.show("fresh", 1_000, false, 2_000);

        assertEquals("fresh", this.queue.current(6_000));
    }

    @Test
    void replaceUpdatesTheShownMessage() {
        this.queue.show("1", 3_000, false, 0);
        this.queue.replace("1", "2", 3_000, 2_000);

        assertEquals("2", this.queue.current(4_999));
    }

    @Test
    void replaceUpdatesAWaitingMessageAndRestartsItsWait() {
        this.queue.show("first", 6_000, false, 0);
        this.queue.show("1", 1_000, false, 0);
        this.queue.replace("1", "2", 1_000, 4_000);

        assertEquals("2", this.queue.current(6_000));
    }

    @Test
    void replaceOfAnExpiredMessageShowsTheNewOne() {
        this.queue.show("first", 6_000, false, 0);
        this.queue.show("1", 1_000, false, 0);
        assertNull(this.queue.current(7_000));
        this.queue.replace("1", "2", 1_000, 7_000);

        assertEquals("2", this.queue.current(7_000));
    }

    @Test
    void anOverriddenMessageCanStillBeReplacedAndCleared() {
        this.queue.show("1", 3_000, false, 0);
        this.queue.show("hint", 1_500, true, 100);
        this.queue.clear("1");
        this.queue.replace("1", "2", 3_000, 200);

        assertEquals("hint", this.queue.current(200));
        assertEquals("2", this.queue.current(1_600));
        this.queue.clear("2");
        assertNull(this.queue.current(1_700));
    }

}
