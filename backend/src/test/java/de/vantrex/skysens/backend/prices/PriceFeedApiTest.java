package de.vantrex.skysens.backend.prices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.backend.prices.application.port.out.HypixelItemsResource;
import de.vantrex.skysens.backend.prices.application.port.out.PriceFeedStore;
import de.vantrex.skysens.backend.prices.application.port.out.SkyHelperPrices;
import de.vantrex.skysens.backend.prices.application.service.PriceFeedService;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogResponse;
import de.vantrex.skysens.shared.bi.api.NetworthGemstoneSlot;
import de.vantrex.skysens.shared.bi.api.NetworthItemCost;
import de.vantrex.skysens.shared.bi.api.NetworthPrestige;
import de.vantrex.skysens.shared.bi.api.PriceFeedHeaders;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * {@code GET /prices/market} and {@code /prices/catalog} end to end with the real database ({@code price_feed}, the
 * upsert) and mocked sources: no SkyHelper or Hypixel requests.
 */
@TestPropertySource(properties = {"skysens.prices.min-market-entries=2", "skysens.prices.min-catalog-items=1"})
class PriceFeedApiTest extends BiApiTestSupport {

    @MockitoBean
    SkyHelperPrices skyHelper;
    @MockitoBean
    HypixelItemsResource hypixelItems;
    @Autowired
    PriceFeedService service;
    @Autowired
    PriceFeedStore store;

    @BeforeEach
    void sourcesAnswer() {
        Map<String, Double> prices = new LinkedHashMap<>();
        prices.put("HYPERION", 1.2e9);
        prices.put("ENCHANTED_DIAMOND", 1234.5);
        when(skyHelper.download()).thenReturn(prices);
        when(hypixelItems.download()).thenReturn(Map.of("TERROR_HELMET", new NetworthCatalogItem("HELMET", null, null,
                null, "Terror Helmet", "LEGENDARY",
                List.of(new NetworthGemstoneSlot("COMBAT", List.of(new NetworthItemCost("COINS", null, null, null,
                        250_000.0)))),
                List.of(List.of(new NetworthItemCost("ESSENCE", "CRIMSON", null, 30, null))),
                new NetworthPrestige("HOT_TERROR_HELMET",
                        List.of(new NetworthItemCost("ITEM", null, "KUUDRA_TEETH", 10, null))))));
        assertThat(service.refresh(PriceFeedName.MARKET)).isTrue();
        assertThat(service.refresh(PriceFeedName.CATALOG)).isTrue();
    }

    private static String gunzip(byte[] gzip) throws IOException {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gzip))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void needsLogin() throws Exception {
        mvc.perform(get(ApiPaths.PRICES_MARKET)).andExpect(status().isUnauthorized());
        mvc.perform(get(ApiPaths.PRICES_CATALOG)).andExpect(status().isUnauthorized());
    }

    @Test
    void servesTheMarketGzippedWithEtagAndFetchedAt() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(ApiPaths.PRICES_MARKET)
                        .header(HttpHeaders.AUTHORIZATION, bearer()).header(HttpHeaders.ACCEPT_ENCODING, "gzip"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_ENCODING, "gzip"))
                .andExpect(header().string(HttpHeaders.VARY, HttpHeaders.ACCEPT_ENCODING))
                .andReturn().getResponse();

        assertThat(gunzip(response.getContentAsByteArray()))
                .isEqualTo("{\"ENCHANTED_DIAMOND\":1234.5,\"HYPERION\":1200000000}");
        PriceFeed current = service.current(PriceFeedName.MARKET).orElseThrow();
        assertThat(response.getHeader(HttpHeaders.ETAG)).isEqualTo(current.etag());
        assertThat(response.getHeader(PriceFeedHeaders.FETCHED_AT))
                .isEqualTo(Long.toString(current.fetchedAt().toEpochMilli()));
    }

    @Test
    void servesPlainJsonToClientsWithoutGzip() throws Exception {
        String body = mvc.perform(get(ApiPaths.PRICES_MARKET).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_ENCODING))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).isEqualTo("{\"ENCHANTED_DIAMOND\":1234.5,\"HYPERION\":1200000000}");
    }

    @Test
    void aMatchingEtagGets304WithoutABody() throws Exception {
        String etag = service.current(PriceFeedName.CATALOG).orElseThrow().etag();

        MockHttpServletResponse response = mvc.perform(get(ApiPaths.PRICES_CATALOG)
                        .header(HttpHeaders.AUTHORIZATION, bearer()).header(HttpHeaders.ACCEPT_ENCODING, "gzip")
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andReturn().getResponse();
        assertThat(response.getContentAsByteArray()).isEmpty();

        mvc.perform(get(ApiPaths.PRICES_CATALOG).header(HttpHeaders.AUTHORIZATION, bearer())
                        .header(HttpHeaders.IF_NONE_MATCH, "\"something-else\""))
                .andExpect(status().isOk());
    }

    @Test
    void servesTheCatalogAsNetworthCatalogResponse() throws Exception {
        byte[] gzip = mvc.perform(get(ApiPaths.PRICES_CATALOG).header(HttpHeaders.AUTHORIZATION, bearer())
                        .header(HttpHeaders.ACCEPT_ENCODING, "gzip"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();

        NetworthCatalogResponse catalog = json.readValue(gunzip(gzip), NetworthCatalogResponse.class);
        assertThat(catalog.fetchedAt()).isPositive();
        NetworthCatalogItem terror = catalog.items().get("TERROR_HELMET");
        assertThat(terror.prestige()).isEqualTo(new NetworthPrestige("HOT_TERROR_HELMET",
                List.of(new NetworthItemCost("ITEM", null, "KUUDRA_TEETH", 10, null))));
        assertThat(terror.gemstoneSlots().getFirst().costs())
                .containsExactly(new NetworthItemCost("COINS", null, null, null, 250_000.0));
        assertThat(terror.upgradeCosts().getFirst())
                .containsExactly(new NetworthItemCost("ESSENCE", "CRIMSON", null, 30, null));
        assertThat(terror.npcSellPrice()).isNull();
    }

    @Test
    void theCopiesAreStoredForTheNextStart() {
        for (PriceFeedName name : PriceFeedName.values()) {
            PriceFeed served = service.current(name).orElseThrow();
            PriceFeed stored = store.load(name).orElseThrow();
            assertThat(stored.etag()).isEqualTo(served.etag());
            assertThat(stored.fetchedAt()).isEqualTo(served.fetchedAt());
            assertThat(stored.gzip()).isEqualTo(served.gzip());
        }
    }
}
