package de.vantrex.skysens.backend.player;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class PlayerRepositoryTest {

    @Autowired
    PlayerRepository players;

    @Test
    void upsertInsertsThenUpdatesNameAndLastSeen() {
        UUID uuid = UUID.randomUUID();
        Instant first = Instant.parse("2026-12-01T10:00:00Z");
        Instant later = Instant.parse("2026-12-02T10:00:00Z");

        players.upsert(uuid, "OldName", first);
        players.upsert(uuid, "NewName", later);

        PlayerRepository.Player player = players.find(uuid).orElseThrow();
        assertThat(player.name()).isEqualTo("NewName");
        assertThat(player.firstSeen().toInstant()).isEqualTo(first);
        assertThat(player.lastSeen().toInstant()).isEqualTo(later);
    }

    @Test
    void unknownPlayerIsEmpty() {
        assertThat(players.find(UUID.randomUUID())).isEmpty();
    }
}
