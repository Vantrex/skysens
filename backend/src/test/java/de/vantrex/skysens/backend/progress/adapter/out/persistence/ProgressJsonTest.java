package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.backend.progress.domain.Catalogs;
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

    @Test
    void profileCacheAndCatalogsRoundTrip() {
        JsonMapper json = JsonMapper.builder().build();
        UUID member = UUID.randomUUID();
        ProfileCacheJson profile = new ProfileCacheJson(ProfileCacheJson.VERSION, new SkyblockProfile(
                UUID.randomUUID(), "Lemon", false, null, 0,
                List.of(new SkyblockProfile.Member(member, Map.of("WHEAT", 1L), List.of()))));
        String text = json.writeValueAsString(profile);
        assertThat(json.readValue(text, ProfileCacheJson.class)).isEqualTo(profile);
        // the shape the delete by member relies on: data -> 'profile' -> 'members' @> [{"uuid": "<uuid>"}]
        assertThat(text).contains("\"profile\":{").contains("\"members\":[{\"uuid\":\"" + member + "\"");

        CatalogsJson catalogs = new CatalogsJson(CatalogsJson.VERSION, new Catalogs(
                List.of(new Catalogs.Category("FARMING",
                        List.of(new Catalogs.CollectionInfo("INK_SACK:3", "Cocoa Beans", List.of(75L, 200L))))),
                List.of(new Catalogs.MinionType("WHEAT", "Wheat Minion", 12))));
        assertThat(json.readValue(json.writeValueAsString(catalogs), CatalogsJson.class)).isEqualTo(catalogs);
    }
}
