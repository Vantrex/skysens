package de.vantrex.skysens.backend.prices.adapter.out.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.vantrex.skysens.backend.prices.domain.PriceSourceException;
import de.vantrex.skysens.shared.bi.api.NetworthCatalogItem;
import de.vantrex.skysens.shared.bi.api.NetworthGemstoneSlot;
import de.vantrex.skysens.shared.bi.api.NetworthItemCost;
import de.vantrex.skysens.shared.bi.api.NetworthPrestige;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Both downloads against a mocked HTTP server ({@code prices/items.json}); no real SkyHelper or Hypixel requests. */
class PriceFeedHttpClientsTest {

    private static final String MARKET_URL = "https://prices.example/pricesV2.json";
    private static final String ITEMS_URL = "https://api.hypixel.example/v2/resources/skyblock/items";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final SkyHelperPricesClient market = new SkyHelperPricesClient(builder.build(), MARKET_URL, 4096);
    private final HypixelItemsClient items = new HypixelItemsClient(builder.build(), ITEMS_URL, 1 << 20);

    private void marketAnswers(String body) {
        server.expect(requestTo(MARKET_URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(body, MediaType.TEXT_PLAIN));
    }

    private static byte[] gzip(String text) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    @Test
    void readsAFlatPriceMapAndAsksForGzip() {
        server.expect(requestTo(MARKET_URL)).andExpect(header(HttpHeaders.ACCEPT_ENCODING, "gzip"))
                .andRespond(withSuccess("{\n  \"ABICASE\": 7600000,\n  \"ENCHANTED_DIAMOND\": 1234.5\n}",
                        MediaType.TEXT_PLAIN));

        assertThat(market.download()).containsExactly(Map.entry("ABICASE", 7_600_000.0),
                Map.entry("ENCHANTED_DIAMOND", 1234.5));
    }

    @Test
    void decompressesAGzipAnswer() throws IOException {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.CONTENT_ENCODING, "gzip");
        server.expect(requestTo(MARKET_URL))
                .andRespond(withSuccess(gzip("{\"A\": 1, \"B\": 2}"), MediaType.TEXT_PLAIN).headers(headers));

        assertThat(market.download()).containsExactly(Map.entry("A", 1.0), Map.entry("B", 2.0));
    }

    @Test
    void refusesAnythingButAFlatNumberMap() {
        for (String body : List.of("{\"A\": \"1\"}", "{\"A\": {\"B\": 1}}", "[1, 2]", "{\"A\": 1} {", "{\"A\": null}",
                "<html>rate limited</html>", "{\"A\": 1")) {
            server.reset();
            marketAnswers(body);
            assertThatThrownBy(market::download).as(body).isInstanceOf(PriceSourceException.class);
        }
    }

    @Test
    void refusesErrorStatusesAndTooLargeAnswers() {
        server.expect(requestTo(MARKET_URL)).andRespond(withServerError());
        assertThatThrownBy(market::download).isInstanceOf(PriceSourceException.class).hasMessageContaining("500");

        server.reset();
        server.expect(requestTo(MARKET_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThatThrownBy(market::download).isInstanceOf(PriceSourceException.class).hasMessageContaining("404");

        server.reset();
        StringBuilder big = new StringBuilder("{");
        for (int i = 0; i < 400; i++) {
            big.append(i == 0 ? "" : ",").append("\"ITEM_").append(i).append("\": ").append(i);
        }
        marketAnswers(big.append('}').toString());
        assertThatThrownBy(market::download).isInstanceOf(PriceSourceException.class)
                .hasMessageContaining("larger than 4096");
    }

    @Test
    void reducesTheItemsResourceToTheCatalogWithoutAKey() {
        server.expect(requestTo(ITEMS_URL)).andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist("API-Key"))
                .andRespond(withSuccess(new ClassPathResource("prices/items.json"), MediaType.APPLICATION_JSON));

        Map<String, NetworthCatalogItem> catalog = items.download();

        // the entry without an id is skipped
        assertThat(catalog.keySet()).containsExactly("DIVAN_HELMET", "TERROR_HELMET", "ARACHNE_BOOTS",
                "SPRUCE_WOOD_STAIRS", "MANDRAA", "STARRED_ADAPTIVE_BOOTS");

        NetworthCatalogItem divan = catalog.get("DIVAN_HELMET");
        assertThat(divan.name()).isEqualTo("Helmet of Divan");
        assertThat(divan.category()).isEqualTo("HELMET");
        assertThat(divan.tier()).isEqualTo("LEGENDARY");
        assertThat(divan.gemstoneSlots()).extracting(NetworthGemstoneSlot::slotType).startsWith("AMBER", "JADE");
        assertThat(divan.gemstoneSlots().getFirst().costs())
                .containsExactly(new NetworthItemCost("ITEM", null, "GEMSTONE_CHAMBER", 1, null));
        assertThat(divan.soulbound()).isNull();
        assertThat(divan.soulboundType()).isNull();
        assertThat(divan.npcSellPrice()).isNull();
        assertThat(divan.upgradeCosts()).isNull();
        assertThat(divan.prestige()).isNull();

        NetworthCatalogItem terror = catalog.get("TERROR_HELMET");
        assertThat(terror.gemstoneSlots().getFirst().costs())
                .contains(new NetworthItemCost("COINS", null, null, null, 250_000.0));
        assertThat(terror.upgradeCosts().getFirst())
                .containsExactly(new NetworthItemCost("ESSENCE", "CRIMSON", null, 30, null));
        assertThat(terror.prestige()).isEqualTo(new NetworthPrestige("HOT_TERROR_HELMET", List.of(
                new NetworthItemCost("ESSENCE", "CRIMSON", null, 150, null),
                new NetworthItemCost("ITEM", null, "KUUDRA_TEETH", 10, null))));

        NetworthCatalogItem arachne = catalog.get("ARACHNE_BOOTS");
        assertThat(arachne.soulbound()).isTrue();
        assertThat(arachne.soulboundType()).isEqualTo("COOP");
        assertThat(arachne.npcSellPrice()).isEqualTo(2000.0);
        assertThat(arachne.upgradeCosts()).hasSize(5);

        assertThat(catalog.get("SPRUCE_WOOD_STAIRS").npcSellPrice()).isEqualTo(0.5);
        // a slot without costs is free: costs stays null
        assertThat(catalog.get("STARRED_ADAPTIVE_BOOTS").gemstoneSlots())
                .containsExactly(new NetworthGemstoneSlot("COMBAT", null));
    }

    @Test
    void refusesAnItemsAnswerWithoutSuccess() {
        server.expect(requestTo(ITEMS_URL))
                .andRespond(withSuccess("{\"success\": false, \"cause\": \"x\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(items::download).isInstanceOf(PriceSourceException.class);

        server.reset();
        server.expect(requestTo(ITEMS_URL)).andRespond(withSuccess("not json", MediaType.APPLICATION_JSON));
        assertThatThrownBy(items::download).isInstanceOf(PriceSourceException.class);
    }
}
