package de.vantrex.skysens.backend.networth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.NetworthApi;
import de.vantrex.skysens.shared.bi.api.NetworthApiResponse;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/**
 * {@code GET /networth/hypixel} through the web layer. The test profile has no Hypixel key, so the view answers
 * {@code DISABLED} and nothing is ever requested; the fetch itself is covered by {@code HypixelNetworthServiceTest}.
 */
class HypixelNetworthApiTest extends BiApiTestSupport {

    @Test
    void needsLoginAndAProfile() throws Exception {
        mvc.perform(get(ApiPaths.NETWORTH_HYPIXEL + "?" + QueryParams.PROFILE + "=" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(ApiPaths.NETWORTH_HYPIXEL).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ApiPaths.NETWORTH_HYPIXEL + "?" + QueryParams.PROFILE + "=nope")
                .header(HttpHeaders.AUTHORIZATION, bearer())).andExpect(status().isBadRequest());
    }

    @Test
    void withoutKeyTheViewIsDisabled() throws Exception {
        UUID profile = UUID.randomUUID();
        String body = mvc.perform(get(ApiPaths.NETWORTH_HYPIXEL + "?" + QueryParams.PROFILE + "=" + profile)
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        NetworthApiResponse response = json.readValue(body, NetworthApiResponse.class);
        assertThat(response.status()).isEqualTo(NetworthApi.UNAVAILABLE);
        assertThat(response.reason()).isEqualTo(NetworthApi.REASON_DISABLED);
        assertThat(response.profile()).isEqualTo(profile.toString());
    }
}
