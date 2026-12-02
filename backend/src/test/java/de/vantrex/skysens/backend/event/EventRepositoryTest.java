package de.vantrex.skysens.backend.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.player.PlayerRepository;
import de.vantrex.skysens.backend.player.ProfileRepository;
import de.vantrex.skysens.backend.query.EventScope;
import de.vantrex.skysens.backend.query.ProfileFilter;
import java.time.Instant;
import java.util.List;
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
 * H2, so the repositories use the target-less form (also valid PostgreSQL).
 */
@SpringBootTest
@ActiveProfiles("test")
class EventRepositoryTest {

    @Autowired
    EventRepository events;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    PlayerRepository players;
    @Autowired
    ProfileRepository profiles;

    private static EventRepository.EventRow row(UUID player, UUID eventId, String type, double coins) {
        Instant at = Instant.parse("2026-12-01T10:00:00Z");
        return new EventRepository.EventRow(player, eventId, null, UUID.randomUUID(), type, "DELTA", at, at, null,
                "hub", null, "WHEAT", 1.0, coins, "skysens", "{\"a\":\"b\"}", 1, false);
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

        assertThat(events.insertIfAbsent(row(player, eventId, "drop.item", 10))).isTrue();
        assertThat(events.insertIfAbsent(row(player, eventId, "drop.item", 10))).isFalse();
        // Same key, different content: still a duplicate, the stored row is kept.
        assertThat(events.insertIfAbsent(row(player, eventId, "profit.gain", 999))).isFalse();

        List<EventRepository.EventRow> stored = events.page(scope(player), null, 10);
        assertThat(stored).hasSize(1);
        assertThat(stored.getFirst().type()).isEqualTo("drop.item");
        assertThat(stored.getFirst().coins()).isEqualTo(10.0);
        assertThat(stored.getFirst().attributes()).isEqualTo("{\"a\":\"b\"}");
    }

    @Test
    void sameEventIdForAnotherPlayerIsNotAConflict() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        players.upsert(a, "A", Instant.now());
        players.upsert(b, "B", Instant.now());
        UUID eventId = UUID.randomUUID();
        assertThat(events.insertIfAbsent(row(a, eventId, "drop.item", 1))).isTrue();
        assertThat(events.insertIfAbsent(row(b, eventId, "drop.item", 1))).isTrue();
    }

    @Test
    void profileTouchWidensFirstAndLastSeen() {
        UUID player = UUID.randomUUID();
        players.upsert(player, "Tester", Instant.now());
        UUID profile = UUID.randomUUID();
        Instant t1 = Instant.parse("2026-12-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-01T12:00:00Z");
        Instant t0 = Instant.parse("2026-11-30T10:00:00Z");

        profiles.touch(player, profile, t1, t2);
        profiles.touch(player, profile, t0, t1);

        ProfileRepository.Profile stored = profiles.list(player).getFirst();
        assertThat(stored.firstSeen()).isEqualTo(t0);
        assertThat(stored.lastSeen()).isEqualTo(t2);
    }

    private static EventScope scope(UUID player) {
        return new EventScope(List.of(player), ProfileFilter.ANY, null, null, List.of());
    }
}
