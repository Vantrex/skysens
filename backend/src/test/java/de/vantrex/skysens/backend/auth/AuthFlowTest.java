package de.vantrex.skysens.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.TestClockConfig;
import de.vantrex.skysens.backend.auth.application.port.out.SessionServer;
import de.vantrex.skysens.backend.auth.application.port.out.SessionServerException;
import de.vantrex.skysens.backend.auth.application.port.out.TokenService;
import de.vantrex.skysens.backend.auth.domain.MojangProfile;
import de.vantrex.skysens.backend.player.application.port.out.PlayerRepository;
import de.vantrex.skysens.backend.player.domain.Player;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.auth.JoinHash;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Challenge, verify, token check and dev-login absence with the default (test) profile; Mojang is mocked. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class AuthFlowTest {

    private static final String ORIGIN = "http://localhost:8080";
    /** Gives every test its own client IP, so per-IP limits of one test don't affect another. */
    private static final AtomicInteger NEXT_IP = new AtomicInteger(1);

    @Autowired
    MockMvc mvc;
    @Autowired
    MutableClock clock;
    @Autowired
    PlayerRepository players;
    @Autowired
    TokenService tokens;
    @MockitoBean
    SessionServer sessionServer;

    private String ip;

    @BeforeEach
    void setUp() {
        reset(sessionServer);
        ip = "10.1.0." + NEXT_IP.getAndIncrement();
    }

    private MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder request, String remoteAddr) {
        return request.with(r -> {
            r.setRemoteAddr(remoteAddr);
            return r;
        });
    }

    private MockHttpServletRequestBuilder json(String path, String body) {
        return from(post(path).contentType(MediaType.APPLICATION_JSON).content(body), ip);
    }

    private String challengeJson(String username) throws Exception {
        return mvc.perform(json(ApiPaths.AUTH_CHALLENGE, "{\"username\":\"" + username + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void challengeReturnsIdNonceAndExpiry() throws Exception {
        long before = clock.millis();
        String response = challengeJson("Steve");
        String nonce = JsonPath.read(response, "$.nonce");
        long expiresAt = ((Number) JsonPath.read(response, "$.expiresAt")).longValue();
        assertThat(nonce).matches("[0-9a-f]{32}");
        assertThat(UUID.fromString(JsonPath.read(response, "$.challengeId"))).isNotNull();
        assertThat(expiresAt).isEqualTo(before + 30_000);
    }

    @Test
    void challengeIgnoresUnknownFields() throws Exception {
        mvc.perform(json(ApiPaths.AUTH_CHALLENGE, "{\"username\":\"Steve\",\"somethingNew\":42}"))
                .andExpect(status().isOk());
    }

    @Test
    void challengeRejectsInvalidUsername() throws Exception {
        for (String body : new String[] {"{\"username\":\"no spaces\"}", "{\"username\":\"abcdefghijklmnopq\"}",
                "{\"username\":\"\"}", "{}"}) {
            mvc.perform(json(ApiPaths.AUTH_CHALLENGE, body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
        mvc.perform(json(ApiPaths.AUTH_CHALLENGE, "not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
    }

    @Test
    void verifyIssuesTokenAndUpsertsPlayer() throws Exception {
        UUID uuid = UUID.randomUUID();
        String response = challengeJson("Notch");
        String id = JsonPath.read(response, "$.challengeId");
        String nonce = JsonPath.read(response, "$.nonce");
        // The backend must ask Mojang with the stored username and JoinHash.of(public origin, nonce).
        when(sessionServer.hasJoined("Notch", JoinHash.of(ORIGIN, nonce)))
                .thenReturn(Optional.of(new MojangProfile(uuid, "Notch")));

        String tokenJson = mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playerUuid").value(uuid.toString()))
                .andExpect(jsonPath("$.playerName").value("Notch"))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(tokenJson, "$.token");
        long expiresAt = ((Number) JsonPath.read(tokenJson, "$.expiresAt")).longValue();
        assertThat(expiresAt).isBetween(clock.millis() + 3_599_000, clock.millis() + 3_600_000);

        SignedJWT jwt = SignedJWT.parse(token);
        assertThat(jwt.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.HS256);
        assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo(uuid.toString());
        assertThat(jwt.getJWTClaimsSet().getStringClaim("name")).isEqualTo("Notch");
        assertThat(jwt.getJWTClaimsSet().getExpirationTime().getTime()).isEqualTo(expiresAt);

        assertThat(players.find(uuid)).get().extracting(Player::name).isEqualTo("Notch");

        // The token passes the filter: an unknown path under /api/v1 then is a 404, not a 401.
        mvc.perform(from(get(ApiPaths.V1 + "/nothing-here"), ip).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.NOT_FOUND));
    }

    @Test
    void challengeIsSingleUse() throws Exception {
        String response = challengeJson("Alex");
        String id = JsonPath.read(response, "$.challengeId");
        String nonce = JsonPath.read(response, "$.nonce");
        when(sessionServer.hasJoined("Alex", JoinHash.of(ORIGIN, nonce)))
                .thenReturn(Optional.of(new MojangProfile(UUID.randomUUID(), "Alex")));

        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}")).andExpect(status().isOk());
        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.CHALLENGE_INVALID));
        verify(sessionServer, times(1)).hasJoined(anyString(), anyString());
    }

    @Test
    void failedVerifyAlsoConsumesTheChallenge() throws Exception {
        String id = JsonPath.read(challengeJson("Herobrine"), "$.challengeId");
        when(sessionServer.hasJoined(eq("Herobrine"), anyString())).thenReturn(Optional.empty());

        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.NOT_JOINED));
        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.CHALLENGE_INVALID));
        verify(sessionServer, times(1)).hasJoined(anyString(), anyString());
    }

    @Test
    void expiredChallengeIsRejectedWithoutAskingMojang() throws Exception {
        String id = JsonPath.read(challengeJson("Slowpoke"), "$.challengeId");
        clock.advance(Duration.ofSeconds(30));

        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.CHALLENGE_INVALID));
        verify(sessionServer, never()).hasJoined(anyString(), anyString());
    }

    @Test
    void unknownChallengeIsRejected() throws Exception {
        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.CHALLENGE_INVALID));
        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.CHALLENGE_INVALID));
        verify(sessionServer, never()).hasJoined(anyString(), anyString());
    }

    @Test
    void challengeIsBoundToItsUsername() throws Exception {
        // Challenge requested for "Victim"; verify must ask Mojang about "Victim", whatever the caller claims.
        String response = challengeJson("Victim");
        String id = JsonPath.read(response, "$.challengeId");
        when(sessionServer.hasJoined(anyString(), anyString())).thenReturn(Optional.empty());

        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\",\"username\":\"Attacker\"}"))
                .andExpect(status().isUnauthorized());
        verify(sessionServer).hasJoined(eq("Victim"), anyString());
        verify(sessionServer, never()).hasJoined(eq("Attacker"), anyString());
    }

    @Test
    void sessionServerFailureIs502() throws Exception {
        String id = JsonPath.read(challengeJson("Unlucky"), "$.challengeId");
        when(sessionServer.hasJoined(anyString(), anyString()))
                .thenThrow(new SessionServerException("down", null));

        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.SESSION_SERVER_UNAVAILABLE));
    }

    @Test
    void manyChallengesForOneNameDoNotBlockIt() throws Exception {
        // Someone else requesting challenges for a name (from many IPs) must not lock its owner out.
        for (int i = 0; i < 30; i++) {
            mvc.perform(from(post(ApiPaths.AUTH_CHALLENGE).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"Popular\"}"), "10.2.0." + (i % 15)))
                    .andExpect(status().isOk());
        }
        String response = challengeJson("Popular");
        String id = JsonPath.read(response, "$.challengeId");
        when(sessionServer.hasJoined(eq("Popular"), anyString()))
                .thenReturn(Optional.of(new MojangProfile(UUID.randomUUID(), "Popular")));
        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}")).andExpect(status().isOk());
    }

    @Test
    void failedVerifiesForANameDoNotBlockIt() throws Exception {
        // No per-username limit: others failing logins in a name (from many IPs) must not lock its owner out.
        when(sessionServer.hasJoined(eq("Target"), anyString())).thenReturn(Optional.empty());
        for (int i = 0; i < 10; i++) {
            String attackerIp = "10.3.0." + i;
            String body = mvc.perform(from(post(ApiPaths.AUTH_CHALLENGE).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"Target\"}"), attackerIp))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            String id = JsonPath.read(body, "$.challengeId");
            mvc.perform(from(post(ApiPaths.AUTH_VERIFY).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"challengeId\":\"" + id + "\"}"), attackerIp))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.NOT_JOINED));
        }
        when(sessionServer.hasJoined(eq("Target"), anyString()))
                .thenReturn(Optional.of(new MojangProfile(UUID.randomUUID(), "Target")));
        String id = JsonPath.read(challengeJson("Target"), "$.challengeId");
        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"" + id + "\"}")).andExpect(status().isOk());
    }

    @Test
    void ipv6IsRateLimitedPerSlash64() throws Exception {
        // 20 requests from 20 different addresses of one /64 use up that prefix's budget ...
        for (int i = 1; i <= 20; i++) {
            mvc.perform(from(post(ApiPaths.AUTH_CHALLENGE).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"Six" + i + "\"}"), "2001:db8:aaaa:1::" + Integer.toHexString(i)))
                    .andExpect(status().isOk());
        }
        mvc.perform(from(post(ApiPaths.AUTH_CHALLENGE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"SixX\"}"), "2001:db8:aaaa:1:ffff:ffff:ffff:ffff"))
                .andExpect(status().isTooManyRequests());
        // ... while the neighbouring /64 still has its own.
        mvc.perform(from(post(ApiPaths.AUTH_CHALLENGE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"SixY\"}"), "2001:db8:aaaa:2::1"))
                .andExpect(status().isOk());
    }

    @Test
    void challengeIsRateLimitedPerIp() throws Exception {
        // Default: 20 per minute and IP.
        for (int i = 0; i < 20; i++) {
            mvc.perform(json(ApiPaths.AUTH_CHALLENGE, "{\"username\":\"IpUser" + i + "\"}")).andExpect(status().isOk());
        }
        mvc.perform(json(ApiPaths.AUTH_CHALLENGE, "{\"username\":\"IpUserX\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        // Forwarded headers don't help: the TCP peer is what counts.
        mvc.perform(json(ApiPaths.AUTH_CHALLENGE, "{\"username\":\"IpUserY\"}").header("X-Forwarded-For", "10.9.9.9"))
                .andExpect(status().isTooManyRequests());
        // After the window the IP may ask again.
        clock.advance(Duration.ofMinutes(1));
        mvc.perform(json(ApiPaths.AUTH_CHALLENGE, "{\"username\":\"IpUserZ\"}")).andExpect(status().isOk());
    }

    @Test
    void verifyIsRateLimitedPerIp() throws Exception {
        for (int i = 0; i < 20; i++) {
            mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"x\"}")).andExpect(status().isUnauthorized());
        }
        mvc.perform(json(ApiPaths.AUTH_VERIFY, "{\"challengeId\":\"x\"}")).andExpect(status().isTooManyRequests());
    }

    @Test
    void protectedPathsNeedAValidToken() throws Exception {
        String path = ApiPaths.V1 + "/events";
        mvc.perform(from(get(path), ip))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.UNAUTHORIZED));
        mvc.perform(from(get(path), ip).header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
        mvc.perform(from(get(path), ip).header("Authorization", "Basic dXNlcjpwdw=="))
                .andExpect(status().isUnauthorized());

        UUID uuid = UUID.randomUUID();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(uuid.toString()).claim("name", "Forger").issuer(ORIGIN)
                .expirationTime(Date.from(clock.instant().plusSeconds(600))).build();

        // Signed with another secret.
        SignedJWT foreign = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        foreign.sign(new MACSigner("another-secret-0123456789abcdef0123456789".getBytes(StandardCharsets.UTF_8)));
        mvc.perform(from(get(path), ip).header("Authorization", "Bearer " + foreign.serialize()))
                .andExpect(status().isUnauthorized());

        // Unsigned ("alg": "none").
        mvc.perform(from(get(path), ip).header("Authorization", "Bearer " + new PlainJWT(claims).serialize()))
                .andExpect(status().isUnauthorized());

        // Right secret, wrong issuer (another backend sharing the secret).
        SignedJWT otherIssuer = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder(claims)
                .issuer("https://other.example.com").build());
        otherIssuer.sign(new MACSigner("test-only-secret-0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8)));
        mvc.perform(from(get(path), ip).header("Authorization", "Bearer " + otherIssuer.serialize()))
                .andExpect(status().isUnauthorized());

        // A real token works until it expires (GET /events exists since T006).
        String token = tokens.issue(uuid, "Valid").token();
        mvc.perform(from(get(path), ip).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        clock.advance(Duration.ofHours(1));
        mvc.perform(from(get(path), ip).header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRenewsAValidTokenUntilTheSessionIsTooOld() throws Exception {
        UUID uuid = UUID.randomUUID();
        String token = tokens.issue(uuid, "Renewer").token();

        // no or a broken token: the bearer filter refuses before the endpoint
        mvc.perform(from(post(ApiPaths.AUTH_REFRESH), ip))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.UNAUTHORIZED));
        mvc.perform(from(post(ApiPaths.AUTH_REFRESH), ip).header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());

        clock.advance(Duration.ofMinutes(50));
        String renewedJson = mvc.perform(from(post(ApiPaths.AUTH_REFRESH), ip).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playerUuid").value(uuid.toString()))
                .andExpect(jsonPath("$.playerName").value("Renewer"))
                .andReturn().getResponse().getContentAsString();
        String renewed = JsonPath.read(renewedJson, "$.token");
        long expiresAt = ((Number) JsonPath.read(renewedJson, "$.expiresAt")).longValue();
        assertThat(expiresAt).isBetween(clock.millis() + 3_599_000, clock.millis() + 3_600_000);
        verify(sessionServer, never()).hasJoined(anyString(), anyString());

        // the old token expires as before; the renewed one works for protected paths
        clock.advance(Duration.ofMinutes(10));
        mvc.perform(from(post(ApiPaths.AUTH_REFRESH), ip).header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mvc.perform(from(get(ApiPaths.V1 + "/events"), ip).header("Authorization", "Bearer " + renewed))
                .andExpect(status().isOk());

        // 24 h after the login no renewal, even with a valid token
        String last = renewed;
        // (renewed was issued 10 min ago and lives 60 min: renew every 45 min)
        for (int i = 0; i < 30; i++) {
            clock.advance(Duration.ofMinutes(45));
            last = JsonPath.read(mvc.perform(from(post(ApiPaths.AUTH_REFRESH), ip)
                            .header("Authorization", "Bearer " + last))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
        }
        clock.advance(Duration.ofMinutes(60 * 24 - 60 - 30 * 45));
        mvc.perform(from(post(ApiPaths.AUTH_REFRESH), ip).header("Authorization", "Bearer " + last))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.SESSION_EXPIRED));
    }

    @Test
    void devLoginDoesNotExistWhenDisabled() throws Exception {
        mvc.perform(from(post(ApiPaths.AUTH_DEV).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Dev\"}"), "127.0.0.1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.NOT_FOUND));
    }
}
