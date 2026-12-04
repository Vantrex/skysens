package de.vantrex.skysens.backend.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.backend.progress.application.port.out.HypixelApi;
import de.vantrex.skysens.backend.progress.application.service.SkyblockProgressService;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.RateLimitInfo;
import de.vantrex.skysens.backend.progress.domain.SkyblockProfile;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * {@code GET /me/skyblock/progress} end to end with the real database (JSONB row, upsert, delete with
 * {@code DELETE /me/data}) and a mocked Hypixel port: no Hypixel requests, no key.
 */
class SkyblockProgressApiTest extends BiApiTestSupport {

    @MockitoBean
    HypixelApi hypixel;
    @Autowired
    SkyblockProgressService service;
    @Autowired
    JdbcClient jdbc;

    private final UUID profile = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    @BeforeEach
    void hypixelAnswers() {
        when(hypixel.configured()).thenReturn(true);
        when(hypixel.catalogs()).thenReturn(new Catalogs(
                List.of(new Catalogs.Category("FARMING",
                        List.of(new Catalogs.CollectionInfo("WHEAT", "Wheat", List.of(50L, 100L, 2500L))))),
                List.of(new Catalogs.MinionType("WHEAT", "Wheat Minion", 12))));
        when(hypixel.profiles(any())).thenAnswer(call -> {
            UUID uuid = call.getArgument(0);
            return new HypixelApi.ProfilesResult.Ok(List.of(new SkyblockProfile(profile, "Lemon", true, null, 1,
                    List.of(new SkyblockProfile.Member(uuid, Map.of("WHEAT", 120L), List.of("WHEAT_1", "WHEAT_2")),
                            new SkyblockProfile.Member(member, Map.of("WHEAT", 30L), List.of("WHEAT_3"))))),
                    new RateLimitInfo(300, 299, 290));
        });
    }

    private SkyblockProgressDto progress(String query) throws Exception {
        String body = mvc.perform(get(ApiPaths.ME_SKYBLOCK_PROGRESS + query)
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readValue(body, SkyblockProgressDto.class);
    }

    @Test
    void needsLogin() throws Exception {
        mvc.perform(get(ApiPaths.ME_SKYBLOCK_PROGRESS)).andExpect(status().isUnauthorized());
    }

    @Test
    void queuesFetchesStoresAndServes() throws Exception {
        assertThat(progress("").status()).isEqualTo(SkyblockProgressStatus.QUEUED);
        service.work();
        verify(hypixel).profiles(player);

        SkyblockProgressDto fresh = progress("");
        assertThat(fresh.status()).isEqualTo(SkyblockProgressStatus.FRESH);
        assertThat(fresh.progress().profileId()).isEqualTo(profile.toString());
        var wheat = fresh.progress().collections().getFirst();
        assertThat(wheat.total()).isEqualTo(150);
        assertThat(wheat.own()).isEqualTo(120);
        assertThat(wheat.tier()).isEqualTo(2);
        assertThat(wheat.nextTierAt()).isEqualTo(2500);
        assertThat(wheat.members()).as("the other member doesn't share").isEmpty();
        assertThat(fresh.progress().minions().uniqueCrafted()).isEqualTo(3);
        assertThat(fresh.progress().minions().slots()).isEqualTo(5 + 1);

        assertThat(progress("?profile=" + profile).progress().profileName()).isEqualTo("Lemon");
        mvc.perform(get(ApiPaths.ME_SKYBLOCK_PROGRESS + "?profile=" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("not_found"));
        mvc.perform(get(ApiPaths.ME_SKYBLOCK_PROGRESS + "?profile=nope").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());

        clock.advance(Duration.ofMinutes(61));
        SkyblockProgressDto refreshing = progress("");
        assertThat(refreshing.status()).isEqualTo(SkyblockProgressStatus.REFRESHING);
        assertThat(refreshing.progress()).isNotNull();
        service.work();
        assertThat(progress("").fetchedAt()).isEqualTo(clock.millis());
    }

    @Test
    void sharingMemberAppearsWithName() throws Exception {
        Instant now = clock.instant();
        jdbc.sql("INSERT INTO player (player_uuid, name, first_seen, last_seen) VALUES (:uuid, 'Sharer', :at, :at)")
                .param("uuid", member).param("at", OffsetDateTime.ofInstant(now, ZoneOffset.UTC)).update();
        jdbc.sql("INSERT INTO coop_share (profile_id, owner_uuid, member_uuid, member_name, granted_at) "
                        + "VALUES (:profile, :owner, :member, 'Me', :at)")
                .param("profile", profile).param("owner", member).param("member", player)
                .param("at", OffsetDateTime.ofInstant(now, ZoneOffset.UTC)).update();
        progress("");
        service.work();

        var members = progress("").progress().collections().getFirst().members();
        assertThat(members).hasSize(1);
        assertThat(members.getFirst().uuid()).isEqualTo(member.toString());
        assertThat(members.getFirst().name()).isEqualTo("Sharer");
        assertThat(members.getFirst().amount()).isEqualTo(30);
    }

    @Test
    void coopMemberReusesTheFetchAndTheListsAreStored() throws Exception {
        progress("");
        service.work();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM skyblock_profile_cache WHERE profile_id = :id").param("id", profile)
                .query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM hypixel_resource_cache WHERE name = 'catalogs'")
                .query(Long.class).single()).isEqualTo(1);

        String body = mvc.perform(get(ApiPaths.ME_SKYBLOCK_PROGRESS + "?profile=" + profile)
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        SkyblockProgressDto reused = json.readValue(body, SkyblockProgressDto.class);
        assertThat(reused.status()).isEqualTo(SkyblockProgressStatus.FRESH);
        assertThat(reused.progress().collections().getFirst().own()).isEqualTo(30);
        verify(hypixel, never()).profiles(member);

        // the member deletes their data: the cached profile lists them and goes too
        mvc.perform(delete(ApiPaths.ME_DATA).header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isOk());
        assertThat(jdbc.sql("SELECT COUNT(*) FROM skyblock_profile_cache WHERE profile_id = :id").param("id", profile)
                .query(Long.class).single()).isZero();
        assertThat(rows()).as("the other player's own row stays").isEqualTo(1);
    }

    @Test
    void deleteMyDataRemovesTheStoredFetch() throws Exception {
        progress("");
        service.work();
        assertThat(rows()).isEqualTo(1);

        mvc.perform(delete(ApiPaths.ME_DATA).header(HttpHeaders.AUTHORIZATION, bearer())).andExpect(status().isOk());
        assertThat(rows()).isZero();
        assertThat(progress("").status()).isEqualTo(SkyblockProgressStatus.QUEUED);
    }

    @Test
    void unreadRowsExpire() throws Exception {
        progress("");
        service.work();
        clock.advance(Duration.ofDays(31));
        service.cleanup();
        assertThat(rows()).isZero();
    }

    @Test
    void withoutKeyTheFeatureIsOffAndStatusSaysSo() throws Exception {
        when(hypixel.configured()).thenReturn(false);
        SkyblockProgressDto dto = progress("");
        assertThat(dto.status()).isEqualTo(SkyblockProgressStatus.UNAVAILABLE);
        assertThat(dto.unavailableReason()).isEqualTo(SkyblockProgressStatus.REASON_DISABLED);
        service.work();
        verify(hypixel, never()).profiles(player);
        mvc.perform(get("/api/status")).andExpect(jsonPath("$.hypixelApi").value("disabled"));
    }

    private long rows() {
        return jdbc.sql("SELECT COUNT(*) FROM skyblock_progress WHERE player_uuid = :uuid").param("uuid", player)
                .query(Long.class).single();
    }
}
