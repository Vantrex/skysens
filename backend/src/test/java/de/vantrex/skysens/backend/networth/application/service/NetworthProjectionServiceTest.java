package de.vantrex.skysens.backend.networth.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.networth.application.port.in.NetworthEventInput;
import de.vantrex.skysens.backend.networth.application.port.out.NetworthItemStore;
import de.vantrex.skysens.backend.networth.application.port.out.NetworthSyncStore;
import de.vantrex.skysens.backend.networth.application.port.out.Savepoints;
import de.vantrex.skysens.backend.networth.domain.ItemChange;
import de.vantrex.skysens.backend.networth.domain.ItemFilter;
import de.vantrex.skysens.backend.networth.domain.StoredItem;
import de.vantrex.skysens.backend.networth.domain.SyncState;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The projection rules with in-memory stores; the SQL is covered by {@code NetworthApiTest} (Docker). */
class NetworthProjectionServiceTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PROFILE = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private final FakeItems items = new FakeItems();
    private final FakeSync sync = new FakeSync();
    private final NetworthProjectionService service = new NetworthProjectionService(items, sync, new FakeSavepoints(),
            Clock.fixed(T0, ZoneOffset.UTC));

    private static NetworthEventInput item(String op, String uid, long reading, double value) {
        return new NetworthEventInput(PROFILE, EventTypes.NETWORTH_ITEM, T0, "ITEM", 1.0, value,
                Map.of("op", op, "uid", uid, "reading", Long.toString(reading)));
    }

    private static NetworthEventInput marker(long seq, Long base, boolean full, long minutes) {
        Map<String, String> attrs = new HashMap<>();
        attrs.put("seq", Long.toString(seq));
        if (base != null) {
            attrs.put("base", Long.toString(base));
        }
        if (full) {
            attrs.put("full", "true");
        }
        return new NetworthEventInput(PROFILE, EventTypes.NETWORTH_READING, T0.plusSeconds(minutes * 60), null, null,
                null, attrs);
    }

    @Test
    void fullListThenChangesThenFullListDropsWhatIsGone() {
        service.apply(PLAYER, List.of(item("ADD", "a", 1, 10), item("ADD", "b", 1, 20), marker(1, null, true, 0)));
        assertThat(items.rows.keySet()).containsExactlyInAnyOrder("a", "b");
        assertThat(sync.state.outOfSync()).isFalse();

        service.apply(PLAYER, List.of(item("UPDATE", "a", 2, 15), item("REMOVE", "b", 2, 0), item("ADD", "c", 2, 5),
                marker(2, 1L, false, 1)));
        assertThat(items.rows.keySet()).containsExactlyInAnyOrder("a", "c");
        assertThat(items.rows.get("a").valueBo()).isEqualTo(15);
        assertThat(sync.state.seq()).isEqualTo(2L);
        assertThat(sync.state.outOfSync()).isFalse();

        // c is gone in the next full list; until its marker arrives the old rows stay
        service.apply(PLAYER, List.of(item("ADD", "a", 3, 15)));
        assertThat(items.rows.keySet()).containsExactlyInAnyOrder("a", "c");
        service.apply(PLAYER, List.of(marker(3, null, true, 2)));
        assertThat(items.rows.keySet()).containsExactly("a");
    }

    @Test
    void fullListAfterASeqRestartDropsRowsWithAHigherSeq() {
        service.apply(PLAYER, List.of(item("ADD", "old", 40, 10), marker(40, null, true, 0)));
        service.apply(PLAYER, List.of(item("ADD", "new", 1, 10), marker(1, null, true, 1)));
        assertThat(items.rows.keySet()).containsExactly("new");
    }

    @Test
    void gapMarksOutOfSyncAndTheNextFullListRepairsIt() {
        service.apply(PLAYER, List.of(item("ADD", "a", 1, 10), marker(1, null, true, 0)));
        service.apply(PLAYER, List.of(item("ADD", "b", 3, 10), marker(3, 2L, false, 5)));
        assertThat(sync.state.outOfSync()).isTrue();
        assertThat(sync.state.outOfSyncSince()).isEqualTo(T0.plusSeconds(300));
        // applied anyway
        assertThat(items.rows.keySet()).containsExactlyInAnyOrder("a", "b");
        service.apply(PLAYER, List.of(item("ADD", "b", 4, 10), marker(4, null, true, 6)));
        assertThat(sync.state.outOfSync()).isFalse();
        assertThat(items.rows.keySet()).containsExactly("b");
    }

    @Test
    void malformedOrFailingEventsAreSkippedAndMarkOutOfSync() {
        items.failOn = "boom";
        service.apply(PLAYER, List.of(
                item("ADD", "a", 1, 10),
                new NetworthEventInput(PROFILE, EventTypes.NETWORTH_ITEM, T0, "X", 1.0, 1.0, Map.of("op", "ADD")),
                item("ADD", "boom", 1, 10),
                item("ADD", "b", 1, 10),
                marker(1, null, true, 0)));
        assertThat(items.rows.keySet()).containsExactlyInAnyOrder("a", "b");
        // the full list in which events failed is incomplete itself
        assertThat(sync.state.outOfSync()).isTrue();
        assertThat(sync.state.seq()).isEqualTo(1L);

        items.failOn = null;
        service.apply(PLAYER, List.of(item("ADD", "a", 2, 10), item("ADD", "b", 2, 10), marker(2, null, true, 1)));
        assertThat(sync.state.outOfSync()).isFalse();
    }

    @Test
    void ignoresOtherTypesAndEventsWithoutProfile() {
        service.apply(PLAYER, List.of(
                new NetworthEventInput(null, EventTypes.NETWORTH_ITEM, T0, "A", 1.0, 1.0,
                        Map.of("op", "ADD", "uid", "a", "reading", "1")),
                new NetworthEventInput(PROFILE, EventTypes.NETWORTH_VALUE, T0, "PURSE", 1.0, 1.0, null)));
        assertThat(items.rows).isEmpty();
        assertThat(sync.saves).isZero();
    }

    @Test
    void deleteSkipsTheUnknownProfile() {
        service.apply(PLAYER, List.of(item("ADD", "a", 1, 10), marker(1, null, true, 0)));
        service.delete(PLAYER, ProfileFilter.UNKNOWN);
        assertThat(items.rows).isNotEmpty();
        service.delete(PLAYER, ProfileFilter.ANY);
        assertThat(items.rows).isEmpty();
        assertThat(sync.state).isEqualTo(SyncState.NONE);
    }

    /** One player and profile; keyed by identity. */
    private static final class FakeItems implements NetworthItemStore {
        Map<String, ItemChange> rows = new LinkedHashMap<>();
        String failOn;

        @Override
        public void upsert(UUID player, UUID profile, ItemChange change, Instant at) {
            rows.put(change.identity(), change);
            if (change.identity().equals(failOn)) {
                throw new IllegalStateException("database says no");
            }
        }

        @Override
        public void remove(UUID player, UUID profile, String identity) {
            rows.remove(identity);
        }

        @Override
        public int retainReading(UUID player, UUID profile, long seq) {
            int before = rows.size();
            rows.values().removeIf(c -> c.reading() != seq);
            return before - rows.size();
        }

        @Override
        public List<StoredItem> page(List<UUID> owners, UUID profile, ItemFilter filter, int limit, int offset) {
            return List.of();
        }

        @Override
        public long count(List<UUID> owners, UUID profile, ItemFilter filter) {
            return 0;
        }

        @Override
        public List<StoredItem> unpriced(List<UUID> owners, UUID profile, ItemFilter filter, int limit) {
            return List.of();
        }

        @Override
        public void delete(UUID player, ProfileFilter filter) {
            rows.clear();
        }
    }

    private static final class FakeSync implements NetworthSyncStore {
        SyncState state = SyncState.NONE;
        int saves;

        @Override
        public SyncState find(UUID player, UUID profile) {
            return state;
        }

        @Override
        public Map<UUID, SyncState> find(List<UUID> owners, UUID profile) {
            return Map.of(PLAYER, state);
        }

        @Override
        public void save(UUID player, UUID profile, SyncState newState) {
            saves++;
            state = newState;
        }

        @Override
        public void delete(UUID player, ProfileFilter filter) {
            state = SyncState.NONE;
        }
    }

    /** Rolls the fakes back like a savepoint: the test's stores are restored when the work throws. */
    private final class FakeSavepoints implements Savepoints {
        @Override
        public void run(Runnable work) {
            Map<String, ItemChange> rows = new LinkedHashMap<>(items.rows);
            SyncState state = sync.state;
            try {
                work.run();
            } catch (RuntimeException e) {
                items.rows = rows;
                sync.state = state;
                throw e;
            }
        }
    }
}
