package de.vantrex.skysens.backend.player.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.backend.player.application.port.out.PlayerRepository;
import de.vantrex.skysens.backend.player.application.port.out.ProfileRepository;
import de.vantrex.skysens.backend.player.domain.Player;
import de.vantrex.skysens.backend.player.domain.Profile;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class PlayerPersistenceAdapterTest {

    @Autowired
    PlayerRepository players;
    @Autowired
    ProfileRepository profiles;

    @Test
    void upsertInsertsThenUpdatesNameAndLastSeen() {
        UUID uuid = UUID.randomUUID();
        Instant first = Instant.parse("2026-12-01T10:00:00Z");
        Instant later = Instant.parse("2026-12-02T10:00:00Z");

        players.upsert(uuid, "OldName", first);
        players.upsert(uuid, "NewName", later);

        Player player = players.find(uuid).orElseThrow();
        assertThat(player.name()).isEqualTo("NewName");
        assertThat(player.firstSeen()).isEqualTo(first);
        assertThat(player.lastSeen()).isEqualTo(later);
    }

    @Test
    void unknownPlayerIsEmpty() {
        assertThat(players.find(UUID.randomUUID())).isEmpty();
    }

    @Test
    void namesOfKnownPlayers() {
        UUID known = UUID.randomUUID();
        players.upsert(known, "Known", Instant.now());
        assertThat(players.names(List.of(known, UUID.randomUUID()))).isEqualTo(Map.of(known, "Known"));
    }

    @Test
    void profileTouchWidensFirstAndLastSeen() {
        UUID player = UUID.randomUUID();
        players.upsert(player, "Tester", Instant.now());
        UUID profile = UUID.randomUUID();
        Instant t1 = Instant.parse("2026-12-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-01T12:00:00Z");
        Instant t0 = Instant.parse("2026-11-30T10:00:00Z");

        profiles.touch(player, profile, t1, t2, null, null);
        profiles.touch(player, profile, t0, t1, null, null);

        Profile stored = profiles.list(player).getFirst();
        assertThat(stored.firstSeen()).isEqualTo(t0);
        assertThat(stored.lastSeen()).isEqualTo(t2);
        assertThat(stored.name()).isNull();
    }

    @Test
    void profileNameOnlyReplacedByANewerOne() {
        UUID player = UUID.randomUUID();
        players.upsert(player, "Tester", Instant.now());
        UUID profile = UUID.randomUUID();
        Instant t1 = Instant.parse("2026-12-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-01T12:00:00Z");

        profiles.touch(player, profile, t2, t2, "Newer", t2);
        // A late upload of an older session.start keeps the newer name.
        profiles.touch(player, profile, t1, t1, "Older", t1);
        assertThat(profiles.list(player).getFirst().name()).isEqualTo("Newer");

        profiles.touch(player, profile, t2.plusSeconds(60), t2.plusSeconds(60), "Newest", t2.plusSeconds(60));
        assertThat(profiles.list(player).getFirst().name()).isEqualTo("Newest");
    }
}
