package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The stored JSON reads back as written, including a member without Collections API (no database needed). */
class ProgressJsonTest {

    @Test
    void roundTrip() {
        JsonMapper json = JsonMapper.builder().build();
        ProgressJson written = new ProgressJson(ProgressJson.VERSION, List.of(new SkyblockProfile(UUID.randomUUID(),
                "Lemon", true, "ironman", 3, List.of(
                new SkyblockProfile.Member(UUID.randomUUID(), Map.of("INK_SACK:3", 80L, "WHEAT", 5_000_000_000L),
                        List.of("WHEAT_1")),
                new SkyblockProfile.Member(UUID.randomUUID(), null, List.of())))));

        String text = json.writeValueAsString(written);
        ProgressJson read = json.readValue(text, ProgressJson.class);

        assertThat(read).isEqualTo(written);
        assertThat(text).contains("\"v\":1").contains("\"profiles\"");
    }
}
