package de.vantrex.skysens.backend.premium;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.backend.premium.application.service.PlayerScaleService;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.LegacyUniformScale;
import de.vantrex.skysens.shared.bi.api.PlayerShape;
import de.vantrex.skysens.shared.bi.api.SharedPlayerScales;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.assertj.core.data.Offset;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

/** Premium check, validation and the public list of shared player scales (T053). */
class PlayerScaleApiTest extends BiApiTestSupport {

    @Autowired
    JdbcClient jdbc;

    private final UUID other = UUID.randomUUID();

    private void makePremium(UUID uuid) {
        jdbc.sql("INSERT INTO premium_player (player_uuid, added_at) VALUES (:uuid, :at)")
                .param("uuid", uuid).param("at", OffsetDateTime.now()).update();
    }

    private void removePremium(UUID uuid) {
        jdbc.sql("DELETE FROM premium_player WHERE player_uuid = :uuid").param("uuid", uuid).update();
    }

    private ResultActions share(UUID as, String body) throws Exception {
        return mvc.perform(put(ApiPaths.ME_PLAYER_SCALE).header(HttpHeaders.AUTHORIZATION, bearer(as))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private SharedPlayerScales list() throws Exception {
        // past the cache lifetime, so the list reflects changes made directly in the database
        clock.advance(PlayerScaleService.CACHE_TTL.plusSeconds(1));
        String body = mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readValue(body, SharedPlayerScales.class);
    }

    @Test
    void meTellsWhetherThePlayerIsPremium() throws Exception {
        mvc.perform(get(ApiPaths.ME).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playerUuid").value(player.toString()))
                .andExpect(jsonPath("$.premium").value(false));
        makePremium(player);
        mvc.perform(get(ApiPaths.ME).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(jsonPath("$.premium").value(true));
    }

    @Test
    void meNeedsALogin() throws Exception {
        mvc.perform(get(ApiPaths.ME)).andExpect(status().isUnauthorized());
    }

    @Test
    void nonPremiumPlayersCannotShare() throws Exception {
        share(player, "{\"scale\":2.0}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.NOT_PREMIUM));
        assertThat(list().scales()).doesNotContainKey(player.toString());
    }

    @Test
    void sharingNeedsALogin() throws Exception {
        mvc.perform(put(ApiPaths.ME_PLAYER_SCALE).contentType(MediaType.APPLICATION_JSON).content("{\"scale\":2.0}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(ApiPaths.ME_PLAYER_SCALE)).andExpect(status().isUnauthorized());
    }

    @Test
    void premiumPlayersShareAndClearTheirScale() throws Exception {
        makePremium(player);
        share(player, "{\"scale\":2.5}").andExpect(status().isNoContent());
        // a write drops the cache: visible at once, without waiting for the cache lifetime
        String body = mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES)).andReturn().getResponse().getContentAsString();
        assertThat(json.readValue(body, SharedPlayerScales.class).scales()).containsEntry(player.toString(), 2.5f);

        share(player, "{\"scale\":0.5}").andExpect(status().isNoContent());
        assertThat(list().scales()).containsEntry(player.toString(), 0.5f);

        mvc.perform(delete(ApiPaths.ME_PLAYER_SCALE).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNoContent());
        assertThat(list().scales()).doesNotContainKey(player.toString());
        // clearing twice is fine
        mvc.perform(delete(ApiPaths.ME_PLAYER_SCALE).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNoContent());
    }

    @Test
    void scaleIsValidated() throws Exception {
        makePremium(player);
        for (String body : new String[] {"{\"scale\":0.05}", "{\"scale\":3.01}", "{\"scale\":-1}", "{}",
                "{\"scale\":null}", "{\"scale\":1e40}"}) {
            share(player, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
        share(player, "{\"scale\":0.1}").andExpect(status().isNoContent());
        share(player, "{\"scale\":3.0}").andExpect(status().isNoContent());
        assertThat(list().scales()).containsEntry(player.toString(), 3.0f);
    }

    @Test
    void perAxisShapeIsSharedWithAUniformScaleForOlderBuilds() throws Exception {
        makePremium(player);
        share(player, "{\"scale\":1.0,\"x\":2.0,\"y\":1.0,\"z\":0.5}").andExpect(status().isNoContent());
        String key = player.toString();
        // uniform value = geometric mean: cube root of 2 * 1 * 0.5 = 1
        mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES)).andExpect(status().isOk())
                .andExpect(jsonPath("$.scales['" + key + "']").value(1.0))
                .andExpect(jsonPath("$.shapes['" + key + "'].x").value(2.0))
                .andExpect(jsonPath("$.shapes['" + key + "'].y").value(1.0))
                .andExpect(jsonPath("$.shapes['" + key + "'].z").value(0.5));
        // the backend derives the uniform value, whatever scale the client sent
        share(player, "{\"scale\":2.9,\"x\":0.5,\"y\":2.0,\"z\":2.0}").andExpect(status().isNoContent());
        assertThat(list().scales().get(key)).isCloseTo((float) Math.cbrt(2), Offset.offset(1e-6f));
        assertThat(list().shapes()).containsEntry(key, new PlayerShape(0.5f, 2f, 2f));
    }

    @Test
    void uniformShareOfAnOlderBuildReplacesAPerAxisShape() throws Exception {
        makePremium(player);
        share(player, "{\"x\":2.0,\"y\":1.0,\"z\":3.0}").andExpect(status().isNoContent());
        share(player, "{\"scale\":0.5}").andExpect(status().isNoContent());
        assertThat(list().shapes()).containsEntry(player.toString(), LegacyUniformScale.shape(0.5f));
        assertThat(list().scales()).containsEntry(player.toString(), 0.5f);
    }

    @Test
    void rowsWithoutAxesAreListedAsUniform() throws Exception {
        // a row from before V4, or from a backend build before T058 (rollback): no axes stored
        makePremium(player);
        jdbc.sql("INSERT INTO player (player_uuid, name, first_seen, last_seen) VALUES (:uuid, 'Old', :at, :at) "
                        + "ON CONFLICT DO NOTHING")
                .param("uuid", player).param("at", OffsetDateTime.now()).update();
        jdbc.sql("INSERT INTO shared_player_scale (player_uuid, scale, updated_at) VALUES (:uuid, 1.75, :at)")
                .param("uuid", player).param("at", OffsetDateTime.now()).update();
        assertThat(list().shapes()).containsEntry(player.toString(), LegacyUniformScale.shape(1.75f));
        assertThat(list().scales()).containsEntry(player.toString(), 1.75f);
    }

    @Test
    void everyAxisIsValidated() throws Exception {
        makePremium(player);
        for (String body : new String[] {"{\"x\":3.01,\"y\":1,\"z\":1}", "{\"x\":1,\"y\":0.05,\"z\":1}",
                "{\"x\":1,\"y\":1,\"z\":-1}", "{\"scale\":1,\"x\":2}", "{\"scale\":1,\"y\":2,\"z\":2}",
                "{\"x\":1,\"y\":1,\"z\":null}", "{\"x\":1e40,\"y\":1,\"z\":1}"}) {
            share(player, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
        share(player, "{\"x\":0.1,\"y\":3.0,\"z\":0.1}").andExpect(status().isNoContent());
        assertThat(list().shapes()).containsEntry(player.toString(), new PlayerShape(0.1f, 3f, 0.1f));
    }

    @Test
    void losingPremiumHidesTheSharedScale() throws Exception {
        makePremium(player);
        share(player, "{\"scale\":1.5}").andExpect(status().isNoContent());
        assertThat(list().scales()).containsKey(player.toString());
        removePremium(player);
        assertThat(list().scales()).doesNotContainKey(player.toString());
        share(player, "{\"scale\":1.5}").andExpect(status().isForbidden());
    }

    @Test
    void publicListDoesNotRevealWhoIsPremium() throws Exception {
        makePremium(other);
        share(other, "{\"scale\":2.0}").andExpect(status().isNoContent());
        mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES)).andExpect(status().isOk())
                .andExpect(jsonPath("$.scales").exists())
                .andExpect(jsonPath("$.premium").doesNotExist());
        // a premium player who shares nothing is not listed anywhere
        makePremium(player);
        mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES))
                .andExpect(content().string(Matchers.not(Matchers.containsString(player.toString()))));
    }

    @Test
    void publicListIsCacheableAndAnswers304() throws Exception {
        makePremium(other);
        share(other, "{\"scale\":2.0}").andExpect(status().isNoContent());
        MockHttpServletResponse first = mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES))
                .andExpect(status().isOk()).andReturn().getResponse();
        String etag = first.getHeader(HttpHeaders.ETAG);
        assertThat(etag).isNotBlank();
        assertThat(first.getHeader(HttpHeaders.CACHE_CONTROL)).contains("max-age=60").contains("public");

        mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        share(other, "{\"scale\":2.05}").andExpect(status().isNoContent());
        MockHttpServletResponse changed = mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES)
                .header(HttpHeaders.IF_NONE_MATCH, etag)).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(changed.getHeader(HttpHeaders.ETAG)).isNotEqualTo(etag);
    }

    @Test
    void publicListIgnoresABearerToken() throws Exception {
        mvc.perform(get(ApiPaths.PUBLIC_PLAYER_SCALES).header(HttpHeaders.AUTHORIZATION, "Bearer nonsense"))
                .andExpect(status().isOk());
    }
}
