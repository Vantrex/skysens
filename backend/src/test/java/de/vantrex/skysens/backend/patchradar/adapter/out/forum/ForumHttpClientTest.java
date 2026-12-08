package de.vantrex.skysens.backend.patchradar.adapter.out.forum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.vantrex.skysens.backend.patchradar.application.service.PatchRadarProperties;
import de.vantrex.skysens.backend.patchradar.domain.FeedResult;
import de.vantrex.skysens.backend.patchradar.domain.ForumException;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import java.io.IOException;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The forum client against a mocked HTTP server: no request ever reaches hypixel.net. */
class ForumHttpClientTest {

    private static final String ALPHA = "https://forum.example/alpha.rss";
    private static final String LIVE = "https://forum.example/live.rss";
    private static final String THREAD = "https://hypixel.net/threads/december-7-mining-remastered-alpha-testing-3"
            + ".6179426/";
    private static final String LAST_MODIFIED = "Tue, 08 Dec 2026 14:07:12 GMT";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final PatchRadarProperties properties = new PatchRadarProperties(true, ALPHA, LIVE, "test-agent/1.0",
            Duration.ofMinutes(3), Duration.ofMinutes(30), Duration.ofSeconds(10), Duration.ofMinutes(1), 3,
            Duration.ofHours(1), Duration.ofSeconds(1), Duration.ofSeconds(1), 1 << 20, Duration.ofMinutes(5), 50e6, 30);
    private final ForumHttpClient client = new ForumHttpClient(builder.build(), properties);

    @Test
    void firstRequestIsUnconditionalAndKeepsLastModified() throws IOException {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.LAST_MODIFIED, LAST_MODIFIED);
        server.expect(requestTo(ALPHA)).andExpect(header(HttpHeaders.USER_AGENT, "test-agent/1.0"))
                .andExpect(headerDoesNotExist(HttpHeaders.IF_MODIFIED_SINCE))
                .andRespond(withSuccess(ForumParsingTest.fixture("alpha.rss"), MediaType.APPLICATION_XML)
                        .headers(headers));

        FeedResult result = client.feed(PatchSource.ALPHA, null);

        assertThat(result.notModified()).isFalse();
        assertThat(result.lastModified()).isEqualTo(LAST_MODIFIED);
        assertThat(result.items()).hasSize(3);
        server.verify();
    }

    @Test
    void conditionalRequestAnswered304() {
        server.expect(requestTo(LIVE)).andExpect(header(HttpHeaders.IF_MODIFIED_SINCE, LAST_MODIFIED))
                .andRespond(withStatus(HttpStatus.NOT_MODIFIED));

        FeedResult result = client.feed(PatchSource.LIVE, LAST_MODIFIED);

        assertThat(result.notModified()).isTrue();
        assertThat(result.lastModified()).isEqualTo(LAST_MODIFIED);
        assertThat(result.items()).isEmpty();
    }

    @Test
    void aChallengePageOrAnErrorIsAFailure() {
        server.expect(requestTo(ALPHA)).andRespond(withStatus(HttpStatus.FORBIDDEN)
                .body("<html>Just a moment...</html>").contentType(MediaType.TEXT_HTML));
        assertThatThrownBy(() -> client.feed(PatchSource.ALPHA, null)).isInstanceOf(ForumException.class)
                .hasMessageContaining("403");

        server.reset();
        server.expect(requestTo(ALPHA)).andRespond(withSuccess("<html>Just a moment...</html>", MediaType.TEXT_HTML));
        assertThatThrownBy(() -> client.feed(PatchSource.ALPHA, null)).isInstanceOf(ForumException.class);
    }

    @Test
    void readsAThreadPage() throws IOException {
        server.expect(requestTo(THREAD)).andExpect(header(HttpHeaders.USER_AGENT, "test-agent/1.0"))
                .andRespond(withSuccess(ForumParsingTest.fixture("thread.html"), MediaType.TEXT_HTML));

        assertThat(client.threadLines(THREAD)).hasSize(43);
    }

    @Test
    void neverFollowsAnythingButAHypixelThreadLink() {
        assertThatThrownBy(() -> client.threadLines("https://evil.example/threads/x.1/"))
                .isInstanceOf(ForumException.class);
        assertThatThrownBy(() -> client.threadLines("https://hypixel.net/threads/x.1/?redirect=1"))
                .isInstanceOf(ForumException.class);
        server.verify();
    }

    @Test
    void refusesTooLargeAnswers() {
        PatchRadarProperties small = new PatchRadarProperties(true, ALPHA, LIVE, "a", Duration.ofMinutes(3),
                Duration.ofMinutes(30), Duration.ofSeconds(10), Duration.ofMinutes(1), 3, Duration.ofHours(1),
                Duration.ofSeconds(1), Duration.ofSeconds(1), 10, Duration.ofMinutes(5), 50e6, 30);
        RestClient.Builder smallBuilder = RestClient.builder();
        MockRestServiceServer smallServer = MockRestServiceServer.bindTo(smallBuilder).build();
        ForumHttpClient smallClient = new ForumHttpClient(smallBuilder.build(), small);
        smallServer.expect(requestTo(ALPHA)).andRespond(withSuccess("<rss><channel></channel></rss>",
                MediaType.APPLICATION_XML));

        assertThatThrownBy(() -> smallClient.feed(PatchSource.ALPHA, null)).isInstanceOf(ForumException.class)
                .hasMessageContaining("larger");
    }
}
