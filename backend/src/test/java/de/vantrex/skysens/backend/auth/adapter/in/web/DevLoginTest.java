package de.vantrex.skysens.backend.auth.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.auth.application.port.out.SessionServer;
import de.vantrex.skysens.backend.player.application.port.out.PlayerRepository;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Dev login with {@code skysens.auth.dev-login=true}: loopback only, offline UUID. */
@SpringBootTest(properties = "skysens.auth.dev-login=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DevLoginTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    PlayerRepository players;
    @MockitoBean
    SessionServer sessionServer;

    private MockHttpServletRequestBuilder devLogin(String username, String remoteAddr) {
        return post(ApiPaths.AUTH_DEV).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\"}")
                .with(r -> {
                    r.setRemoteAddr(remoteAddr);
                    return r;
                });
    }

    @Test
    void loopbackGetsTokenForOfflineUuid() throws Exception {
        UUID offline = UUID.nameUUIDFromBytes("OfflinePlayer:DevPlayer".getBytes(StandardCharsets.UTF_8));
        mvc.perform(devLogin("DevPlayer", "127.0.0.1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playerUuid").value(offline.toString()))
                .andExpect(jsonPath("$.playerName").value("DevPlayer"))
                .andExpect(jsonPath("$.token").isString());
        assertThat(players.find(offline)).isPresent();

        mvc.perform(devLogin("DevPlayer", "0:0:0:0:0:0:0:1")).andExpect(status().isOk());
        mvc.perform(devLogin("DevPlayer", "::1")).andExpect(status().isOk());
    }

    @Test
    void nonLoopbackIsForbidden() throws Exception {
        for (String address : new String[] {"10.0.0.5", "192.168.1.2", "203.0.113.7", "fe80::1", "", "localhost"}) {
            mvc.perform(devLogin("DevPlayer", address))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.FORBIDDEN));
        }
        // A forwarded header naming loopback doesn't count.
        mvc.perform(devLogin("DevPlayer", "10.0.0.5").header("X-Forwarded-For", "127.0.0.1")
                        .header("Forwarded", "for=127.0.0.1"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidUsernameIsRejected() throws Exception {
        mvc.perform(devLogin("bad name", "127.0.0.1")).andExpect(status().isBadRequest());
    }

    @Test
    void isLoopback() {
        assertThat(DevLoginController.isLoopback("127.0.0.1")).isTrue();
        assertThat(DevLoginController.isLoopback("127.5.6.7")).isTrue();
        assertThat(DevLoginController.isLoopback("::1")).isTrue();
        assertThat(DevLoginController.isLoopback("::ffff:127.0.0.1")).isTrue();
        assertThat(DevLoginController.isLoopback("10.0.0.1")).isFalse();
        assertThat(DevLoginController.isLoopback("localhost")).isFalse();
        assertThat(DevLoginController.isLoopback(null)).isFalse();
    }
}
