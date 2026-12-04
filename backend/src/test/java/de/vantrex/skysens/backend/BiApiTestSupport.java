package de.vantrex.skysens.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.vantrex.skysens.backend.auth.application.port.out.SessionServer;
import de.vantrex.skysens.backend.auth.application.port.out.TokenService;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.EventBatch;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Base of the BI API tests: MockMvc, a token per test player, an event builder and a movable clock. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
public abstract class BiApiTestSupport {

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected TokenService tokens;
    @Autowired
    protected JsonMapper json;
    @Autowired
    protected MutableClock clock;
    @MockitoBean
    SessionServer sessionServer;

    /** A fresh player per test, so tests sharing the in-memory database don't see each other's events. */
    protected final UUID player = UUID.randomUUID();

    protected String bearer() {
        return bearer(player);
    }

    protected String bearer(UUID uuid) {
        return "Bearer " + tokens.issue(uuid, "P" + uuid.toString().substring(0, 8)).token();
    }

    protected MockHttpServletRequestBuilder postBatch(UUID as, EventBatch batch) {
        return post(ApiPaths.EVENTS).header(HttpHeaders.AUTHORIZATION, bearer(as))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(batch));
    }

    protected IngestResult ingest(EventDto... events) throws Exception {
        return ingest(player, events);
    }

    protected IngestResult ingest(UUID as, EventDto... events) throws Exception {
        String body = mvc.perform(postBatch(as, new EventBatch(EventLimits.SCHEMA_VERSION, List.of(events))))
                .andReturn().getResponse().getContentAsString();
        return json.readValue(body, IngestResult.class);
    }

    protected static Ev ev(String type, String kind, long at) {
        return new Ev(type, kind, at);
    }

    /** Builder for test events with sensible defaults. */
    protected static final class Ev {
        String eventId = UUID.randomUUID().toString();
        final String type;
        final String kind;
        final long at;
        Long durationMs;
        String profileId;
        String sessionId = "11111111-1111-1111-1111-111111111111";
        String island = "hub";
        String key;
        Double amount;
        Double coins;
        String source = "skysens";
        Map<String, String> attributes;

        Ev(String type, String kind, long at) {
            this.type = type;
            this.kind = kind;
            this.at = at;
        }

        public Ev id(String id) {
            this.eventId = id;
            return this;
        }

        public Ev duration(long ms) {
            this.durationMs = ms;
            return this;
        }

        public Ev profile(UUID profile) {
            this.profileId = profile == null ? null : profile.toString();
            return this;
        }

        public Ev session(UUID session) {
            this.sessionId = session.toString();
            return this;
        }

        public Ev island(String island) {
            this.island = island;
            return this;
        }

        public Ev key(String key) {
            this.key = key;
            return this;
        }

        public Ev amount(double amount) {
            this.amount = amount;
            return this;
        }

        public Ev coins(double coins) {
            this.coins = coins;
            return this;
        }

        public Ev source(String source) {
            this.source = source;
            return this;
        }

        public Ev attributes(Map<String, String> attributes) {
            this.attributes = attributes;
            return this;
        }

        public EventDto dto() {
            return new EventDto(eventId, type, kind, at, durationMs, profileId, sessionId, island, null, key, amount,
                    coins, source, attributes);
        }
    }
}
