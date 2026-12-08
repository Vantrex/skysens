package de.vantrex.skysens.backend.networth.adapter.out.hypixel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.vantrex.skysens.backend.networth.application.port.out.BazaarSource;
import de.vantrex.skysens.backend.networth.domain.api.BazaarQuotes;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The public bazaar against a mocked server: top of each summary, never a key. */
class HypixelBazaarClientTest {

    private static final String BASE = "https://api.hypixel.example";

    @Test
    void readsTheTopOfBothSummariesWithoutKey() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE + HypixelBazaarClient.PATH)).andExpect(headerDoesNotExist("API-Key"))
                .andRespond(withSuccess("""
                        {"success":true,"products":{
                          "WHEAT":{"product_id":"WHEAT","sell_summary":[{"amount":5,"pricePerUnit":2.1,"orders":1},
                            {"amount":5,"pricePerUnit":2.0,"orders":1}],"buy_summary":[{"amount":9,"pricePerUnit":3.4}]},
                          "EMPTY":{"sell_summary":[],"buy_summary":[]}}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + HypixelBazaarClient.PATH)).andRespond(withServerError());

        HypixelBazaarClient client = new HypixelBazaarClient(builder.build());
        BazaarQuotes quotes = client.load();
        assertThat(quotes.buyOrder("WHEAT")).isEqualTo(OptionalDouble.of(2.1));
        assertThat(quotes.instaBuy("WHEAT")).isEqualTo(OptionalDouble.of(3.4));
        assertThat(quotes.buyOrder("EMPTY")).isEmpty();
        assertThat(quotes.instaBuy("NOT_THERE")).isEmpty();
        assertThatThrownBy(client::load).isInstanceOf(BazaarSource.BazaarUnavailableException.class);
        server.verify();
    }
}
