package de.vantrex.skysens.backend.event.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.event.application.port.out.EventRepository;
import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.player.application.port.out.PlayerRepository;
import de.vantrex.skysens.backend.query.application.port.out.EventReadRepository;
import de.vantrex.skysens.backend.query.domain.EventScope;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/**
 * Proof asked for by bi.md#idempotent-ingest: on H2 ({@code MODE=PostgreSQL}, every profile but prod)
 * {@code INSERT ... ON CONFLICT DO NOTHING} works <em>without</em> a conflict target and reports 1 for a new row and 0
 * for an existing one, which is the ingest's duplicate count. The form with a target {@code (cols)} is not parsed by
 * H2, so the adapters use the target-less form (also valid PostgreSQL).
 */
@SpringBootTest
@ActiveProfiles("test")
class EventPersistenceAdapterTest {

    @Autowired
    EventRepository events;
    @Autowired
    EventReadRepository reads;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    PlayerRepository players;

    private static EventRecord event(UUID player, UUID eventId, String type, double coins) {
        Instant at = Instant.parse("2026-12-01T10:00:00Z");
        return new EventRecord(player, eventId, null, UUID.randomUUID(), type, "DELTA", at, at, null,
                "hub", null, "WHEAT", 1.0, coins, "skysens", Map.of("a", "b"), 1, false);
    }

    @Test
    void h2OnConflictProbe() {
        UUID id = UUID.randomUUID();
        // With a conflict target H2 doesn't parse it.
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO player (player_uuid, name, first_seen, last_seen) "
                        + "VALUES (:id, 'x', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) ON CONFLICT (player_uuid) DO NOTHING")
                .param("id", id).update())
                .isInstanceOf(BadSqlGrammarException.class);
        String noTarget = "INSERT INTO player (player_uuid, name, first_seen, last_seen) "
                + "VALUES (:id, 'x', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) ON CONFLICT DO NOTHING";
        assertThat(jdbc.sql(noTarget).param("id", id).update()).isEqualTo(1);
        assertThat(jdbc.sql(noTarget).param("id", id).update()).isEqualTo(0);
    }

    @Test
    void insertIfAbsentInsertsOnceAndNeverOverwrites() {
        UUID player = UUID.randomUUID();
        players.upsert(player, "Tester", Instant.now());
        UUID eventId = UUID.randomUUID();

        assertThat(events.insertIfAbsent(event(player, eventId, "drop.item", 10))).isTrue();
        assertThat(events.insertIfAbsent(event(player, eventId, "drop.item", 10))).isFalse();
        // Same key, different content: still a duplicate, the stored row is kept.
        assertThat(events.insertIfAbsent(event(player, eventId, "profit.gain", 999))).isFalse();

        List<EventRecord> stored = reads.page(scope(player), null, 10);
        assertThat(stored).hasSize(1);
        assertThat(stored.getFirst().type()).isEqualTo("drop.item");
        assertThat(stored.getFirst().coins()).isEqualTo(10.0);
        assertThat(stored.getFirst().attributes()).isEqualTo(Map.of("a", "b"));
        assertThat(jdbc.sql("SELECT attributes FROM event WHERE player_uuid = :p").param("p", player)
                .query(String.class).single()).isEqualTo("{\"a\":\"b\"}");
    }

    @Test
    void sameEventIdForAnotherPlayerIsNotAConflict() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        players.upsert(a, "A", Instant.now());
        players.upsert(b, "B", Instant.now());
        UUID eventId = UUID.randomUUID();
        assertThat(events.insertIfAbsent(event(a, eventId, "drop.item", 1))).isTrue();
        assertThat(events.insertIfAbsent(event(b, eventId, "drop.item", 1))).isTrue();
    }

    private static EventScope scope(UUID player) {
        return new EventScope(List.of(player), ProfileFilter.ANY, null, null, List.of());
    }
}
