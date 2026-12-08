package de.vantrex.skysens.backend.networth.domain.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.vantrex.skysens.backend.networth.domain.api.ApiProfileMapper.MemberInput;
import de.vantrex.skysens.backend.networth.domain.api.ApiValuation.MemberValues;
import de.vantrex.skysens.shared.bi.api.NetworthApi;
import de.vantrex.skysens.shared.bi.api.NetworthApiCategoryDto;
import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.networth.calculator.ProfileNetworthCalculator;
import de.vantrex.skysens.shared.networth.catalog.CatalogItems;
import de.vantrex.skysens.shared.networth.price.NetworthPriceBook;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The four engine runs of a member become the tracker's 8 numbers per category; hidden categories stay hidden. */
class ApiValuationTest {

    private final Map<String, Object> body = NbtFixtures.load("/hypixel/networth-profiles.json");

    @Test
    void valuesPerCategoryWithBothPriceModes() {
        Map<String, Object> profile = ApiProfileMapper.profile(body, ApiProfileMapperTest.PROFILE).orElseThrow();
        MemberInput input = ApiProfileMapper.member(ApiProfileMapperTest.PLAYER,
                ApiProfileMapper.members(profile).get(ApiProfileMapperTest.PLAYER), profile, null, false);
        BazaarQuotes bazaar = new BazaarQuotes(Map.of("WHEAT", new BazaarQuotes.Quote(2, 3),
                "ENCHANTED_DIAMOND", new BazaarQuotes.Quote(150, 170)));
        PriceBook market = PriceBook.of(Map.of("ESSENCE_WITHER", 4000.0));
        PriceBook bo = NetworthPriceBook.builder().bazaar(bazaar, NetworthPriceMode.BO).market(market).build();
        PriceBook ib = NetworthPriceBook.builder().bazaar(bazaar, NetworthPriceMode.IB).market(market).build();

        MemberValues values = ApiValuation.value(input, new ProfileNetworthCalculator(CatalogItems.fromFeed(Map.of())),
                bo, ib);

        NetworthApiCategoryDto purse = category(values, NetworthCategories.PURSE);
        assertThat(purse.values().valueBo()).isEqualTo(123456.7);
        assertThat(purse.values().valueIb()).isEqualTo(123456.7);
        NetworthApiCategoryDto sacks = category(values, NetworthCategories.SACKS);
        // 10 enchanted diamonds and 300 wheat; the mining sack item itself has no price here
        assertThat(sacks.values().valueBo()).isCloseTo(10 * 150 + 300 * 2, within(1e-6));
        assertThat(sacks.values().valueIb()).isCloseTo(10 * 170 + 300 * 3, within(1e-6));
        assertThat(sacks.items()).isEqualTo(3);
        assertThat(sacks.unpriced()).isEqualTo(1);
        assertThat(category(values, NetworthCategories.ESSENCE).values().valueBo()).isEqualTo(50 * 4000.0);
        assertThat(category(values, NetworthCategories.MUSEUM).state()).isEqualTo(NetworthApi.STATE_NOT_FETCHED);
        assertThat(category(values, NetworthCategories.MUSEUM).values()).isNull();
        // the order is the tracker's, OTHER last
        assertThat(values.categories().getFirst().category()).isEqualTo(NetworthCategories.PURSE);
        assertThat(values.categories().getLast().category()).isEqualTo(NetworthApi.CATEGORY_OTHER);

        // pets: their own row and the list with their values in all runs
        assertThat(category(values, NetworthCategories.PETS).state()).isEqualTo(NetworthApi.STATE_OK);
        assertThat(values.pets()).hasSize(1);
        assertThat(values.pets().getFirst().type()).isEqualTo("BEE");
        assertThat(values.pets().getFirst().tier()).isEqualTo("LEGENDARY");
        assertThat(values.pets().getFirst().active()).isTrue();
        assertThat(values.pets().getFirst().level()).isNotNull();
        // every category the API can show is a row, also when empty or hidden
        assertThat(values.categories()).extracting(NetworthApiCategoryDto::category).contains(
                NetworthCategories.ESSENCE, NetworthCategories.SACKS, NetworthCategories.FISHING_BAG,
                NetworthCategories.POTION_BAG, NetworthCategories.QUIVER, NetworthCategories.PERSONAL_VAULT,
                NetworthCategories.MUSEUM, NetworthCategories.BANK_COOP, NetworthCategories.BANK_PERSONAL,
                NetworthCategories.PETS);

        double sum = values.categories().stream().filter(c -> c.values() != null)
                .mapToDouble(c -> c.values().valueBo()).sum();
        assertThat(values.totals().valueBo()).isCloseTo(sum, within(1e-6));
    }

    private static NetworthApiCategoryDto category(MemberValues values, String category) {
        return values.categories().stream().filter(c -> c.category().equals(category)).findFirst().orElseThrow();
    }
}
