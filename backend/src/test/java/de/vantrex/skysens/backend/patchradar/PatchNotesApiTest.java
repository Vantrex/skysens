package de.vantrex.skysens.backend.patchradar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.backend.patchradar.application.port.out.ForumSource;
import de.vantrex.skysens.backend.patchradar.application.port.out.MarketSource;
import de.vantrex.skysens.backend.patchradar.domain.BazaarMarket;
import de.vantrex.skysens.backend.patchradar.application.port.out.PatchNoteStore;
import de.vantrex.skysens.backend.patchradar.application.service.PatchRadarService;
import de.vantrex.skysens.backend.patchradar.domain.FeedItem;
import de.vantrex.skysens.backend.patchradar.domain.FeedResult;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import de.vantrex.skysens.backend.prices.application.port.out.HypixelItemsResource;
import de.vantrex.skysens.backend.prices.application.port.out.SkyHelperPrices;
import de.vantrex.skysens.backend.prices.application.service.PriceFeedService;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.PatchNoteDto;
import de.vantrex.skysens.shared.bi.api.PatchNotesResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * {@code GET /patch-notes} end to end with the real database ({@code patch_note}, Flyway V8) and a mocked forum and
 * catalog source: no request reaches hypixel.net.
 */
@TestPropertySource(properties = {"skysens.prices.min-catalog-items=1", "skysens.patch-radar.requests-per-minute=1000",
        "skysens.patch-radar.min-weekly-coins=1"})
class PatchNotesApiTest extends BiApiTestSupport {

    @MockitoBean
    ForumSource forum;
    @MockitoBean
    HypixelItemsResource hypixelItems;
    @MockitoBean
    SkyHelperPrices skyHelper;
    @MockitoBean
    MarketSource bazaar;
    @Autowired
    PatchRadarService service;
    @Autowired
    PriceFeedService prices;
    @Autowired
    PatchNoteStore store;

    private static NetworthCatalogItem named(String name) {
        return new NetworthCatalogItem("ITEM", null, null, null, name, "RARE", null, null, null);
    }

    @Test
    void isPublic() throws Exception {
        mvc.perform(get(ApiPaths.PUBLIC_PATCH_NOTES)).andExpect(status().isOk());
    }

    @Test
    void thePushChannelNeedsLogin() throws Exception {
        mvc.perform(get(ApiPaths.PUSH).header(HttpHeaders.CONNECTION, "Upgrade").header(HttpHeaders.UPGRADE,
                "websocket")).andExpect(status().isUnauthorized());
    }

    @Test
    void storesPolledNotesAndServesThemWithItemsAndAnEtag() throws Exception {
        long threadId = ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L);
        String url = "https://hypixel.net/threads/api-test." + threadId + "/";
        Instant published = Instant.parse("2030-01-01T00:00:00Z").plusSeconds(threadId % 100_000);
        when(hypixelItems.download()).thenReturn(Map.of("GOLEMHEART_LANTERN", named("Golemheart Lantern")));
        assertThat(prices.refresh(PriceFeedName.CATALOG)).isTrue();
        when(forum.feed(any(), isNull())).thenReturn(new FeedResult(false, null, List.of()));
        when(forum.feed(eq(PatchSource.ALPHA), isNull())).thenReturn(new FeedResult(false, null, List.of(
                new FeedItem(threadId, PatchSource.ALPHA, "[Test] Alpha note", url, published, "Hypixel Team", ""),
                new FeedItem(threadId + 1, PatchSource.ALPHA, "Player thread", url, published, "ExamplePlayer",
                        ""))));
        when(forum.threadLines(url)).thenReturn(List.of(NoteLine.of("Changes", 0,
                "Increased the drop rate of the Golemheart Lantern"), NoteLine.of("Changes", 1, "Nothing")));
        when(forum.contentLines(anyString())).thenReturn(List.of());
        when(bazaar.load()).thenReturn(new BazaarMarket(Map.of("GOLEMHEART_LANTERN",
                new BazaarMarket.Product(1000, 900, 50, 50))));

        service.poll();

        assertThat(store.stored(List.of(threadId, threadId + 1))).containsExactly(Map.entry(threadId, true));
        MockHttpServletResponse first = mvc.perform(get(ApiPaths.PUBLIC_PATCH_NOTES).param("limit", "50"))
                .andExpect(status().isOk()).andReturn().getResponse();
        PatchNotesResponse body = json.readValue(first.getContentAsString(), PatchNotesResponse.class);
        PatchNoteDto note = body.notes().stream().filter(n -> n.id() == threadId).findFirst().orElseThrow();
        assertThat(note.source()).isEqualTo(PatchNoteDto.ALPHA);
        assertThat(note.title()).isEqualTo("[Test] Alpha note");
        assertThat(note.url()).isEqualTo(url);
        assertThat(note.publishedAt()).isEqualTo(published.toEpochMilli());
        assertThat(note.lines()).hasSize(2);
        assertThat(note.lines().getFirst().section()).isEqualTo("Changes");
        assertThat(note.lines().getFirst().items()).containsExactly("GOLEMHEART_LANTERN");
        assertThat(note.lines().get(1).depth()).isEqualTo(1);
        assertThat(body.itemNames()).containsEntry("GOLEMHEART_LANTERN", "Golemheart Lantern");
        assertThat(note.suggestions()).singleElement().satisfies(idea -> {
            assertThat(idea.item()).isEqualTo("GOLEMHEART_LANTERN");
            assertThat(idea.direction()).isEqualTo("DOWN");
            assertThat(idea.action()).isEqualTo("SELL_OFFER");
            assertThat(idea.price()).isEqualTo(999.9);
        });

        String etag = first.getHeader(HttpHeaders.ETAG);
        assertThat(etag).isNotBlank();
        mvc.perform(get(ApiPaths.PUBLIC_PATCH_NOTES).param("limit", "50")
                .header(HttpHeaders.IF_NONE_MATCH, etag)).andExpect(status().isNotModified());
    }

    @Test
    void readsBackWhatWasSaved() {
        long threadId = ThreadLocalRandom.current().nextLong(2_000_000_000L, 3_000_000_000L);
        PatchNote note = new PatchNote(threadId, PatchSource.LIVE, "Live note", "https://hypixel.net/threads/l."
                + threadId + "/", Instant.parse("2020-01-01T00:00:00Z"), Instant.parse("2020-01-01T00:01:00Z"),
                false, List.of(new NoteLine("Fixes", 2, "Fixed \"quotes\" and ünïcode", List.of("A", "B"))));
        store.save(note);

        assertThat(store.all()).contains(note);
        assertThat(store.stored(List.of(threadId))).containsExactly(Map.entry(threadId, false));
    }

    @Test
    void refusesABadLimit() throws Exception {
        mvc.perform(get(ApiPaths.PUBLIC_PATCH_NOTES).param("limit", "51"))
                .andExpect(status().isBadRequest());
    }
}
