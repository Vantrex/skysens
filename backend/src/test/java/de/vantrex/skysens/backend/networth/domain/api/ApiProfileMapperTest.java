package de.vantrex.skysens.backend.networth.domain.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.backend.networth.domain.api.ApiProfileMapper.MemberInput;
import de.vantrex.skysens.shared.bi.api.NetworthApi;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.networth.model.NwItem;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Hypixel's profile and museum answers (constructed fixtures {@code hypixel/networth-*.json}, made-up UUIDs, item data
 * encoded as Hypixel sends it) to the engine's input.
 */
class ApiProfileMapperTest {

    static final UUID PROFILE = UUID.fromString("6f6f6f6f-6f6f-4f6f-8f6f-6f6f6f6f6f6f");
    static final UUID PLAYER = UUID.fromString("1f2e3d4c-5b6a-4798-8a7b-6c5d4e3f2a1b");
    static final UUID MEMBER = UUID.fromString("2a2a2a2a-2a2a-4a2a-8a2a-2a2a2a2a2a2a");
    static final UUID LEFT = UUID.fromString("3c3c3c3c-3c3c-4c3c-8c3c-3c3c3c3c3c3c");

    private final Map<String, Object> body = NbtFixtures.load("/hypixel/networth-profiles.json");
    private final Map<String, Object> museumBody = NbtFixtures.load("/hypixel/networth-museum.json");

    private Map<String, Object> profile() {
        return ApiProfileMapper.profile(body, PROFILE).orElseThrow();
    }

    private MemberInput player() {
        Map<String, Object> profile = profile();
        return ApiProfileMapper.member(PLAYER, ApiProfileMapper.members(profile).get(PLAYER), profile,
                ApiProfileMapper.museumMember(museumBody, PLAYER), true);
    }

    private static List<String> ids(MemberInput input, String category) {
        return input.input().items().getOrDefault(category, List.of()).stream().map(NwItem::resolvedId).toList();
    }

    @Test
    void findsTheProfileByIdWithOrWithoutDashesAndOnlyCurrentMembers() {
        assertThat(ApiProfileMapper.profile(body, PROFILE)).isPresent();
        assertThat(ApiProfileMapper.profile(body, UUID.fromString("7a7a7a7a-7a7a-4a7a-8a7a-7a7a7a7a7a7a")))
                .isPresent();
        assertThat(ApiProfileMapper.profile(body, UUID.randomUUID())).isEmpty();
        assertThat(ApiProfileMapper.members(profile()).keySet()).containsExactly(PLAYER, MEMBER);
        assertThat(ApiProfileMapper.members(profile())).doesNotContainKey(LEFT);
    }

    @Test
    void decodesTheInventoryBlobsIntoItems() {
        MemberInput input = player();
        // empty slots and items without SkyBlock attributes are skipped
        assertThat(ids(input, NetworthCategories.INVENTORY)).containsExactly("ASPECT_OF_THE_END",
                "ENCHANTED_DIAMOND");
        NwItem aote = input.input().items().get(NetworthCategories.INVENTORY).getFirst();
        assertThat(aote.name()).isEqualTo("§9Aspect of the End");
        assertThat(aote.lore()).containsExactly("§7Damage: §c+100", "§9§lRARE SWORD");
        assertThat(aote.count()).isEqualTo(1);
        assertThat(aote.extra()).containsEntry("modifier", "heroic");
        assertThat(input.input().items().get(NetworthCategories.INVENTORY).get(1).count()).isEqualTo(64);

        assertThat(ids(input, NetworthCategories.ARMOR)).containsExactly("FARM_SUIT_BOOTS");
        assertThat(ids(input, NetworthCategories.EQUIPMENT)).containsExactly("ZOMBIE_HEART", "LAVA_BELT");
        assertThat(ids(input, NetworthCategories.ACCESSORIES)).containsExactly("SPEED_TALISMAN");
        assertThat(ids(input, NetworthCategories.QUIVER)).containsExactly("ARROW");
        assertThat(ids(input, NetworthCategories.PERSONAL_VAULT)).isEmpty();
        // backpack contents of every page, then the backpacks themselves
        assertThat(ids(input, NetworthCategories.BACKPACKS)).containsExactly("ENCHANTED_DIAMOND", "ENCHANTED_GOLD",
                "LARGE_BACKPACK");
    }

    @Test
    void wardrobeComesFromTheLoadoutWhenThereIsOne() {
        MemberInput input = player();
        assertThat(ids(input, NetworthCategories.WARDROBE)).containsExactly("FARM_SUIT_HELMET", "FARM_SUIT_BOOTS");
    }

    @Test
    void sacksEssencePetsAndCoins() {
        MemberInput input = player();
        assertThat(ids(input, NetworthCategories.SACKS)).containsExactly("LARGE_MINING_SACK", "ENCHANTED_DIAMOND",
                "WHEAT");
        NwItem wheat = input.input().items().get(NetworthCategories.SACKS).get(2);
        assertThat(wheat.count()).isEqualTo(300);
        assertThat(wheat.extra()).isEmpty();
        assertThat(ids(input, NetworthCategories.ESSENCE)).containsExactly("ESSENCE_WITHER");

        NwItem bee = input.input().items().get(NetworthCategories.PETS).getFirst();
        assertThat(bee.extra().get("petInfo")).isInstanceOf(Map.class);
        assertThat(NbtFixtures.asMap(bee.extra().get("petInfo"))).containsEntry("type", "BEE")
                .containsEntry("tier", "LEGENDARY");

        assertThat(input.input().coins()).containsEntry(NetworthCategories.PURSE, 123456.7)
                .containsEntry(NetworthCategories.BANK_PERSONAL, 1_000_000.0)
                .containsEntry(NetworthCategories.BANK_COOP, 2_500_000.5);
    }

    @Test
    void museumSkipsBorrowedItemsAndAddsSpecialItems() {
        MemberInput input = player();
        assertThat(ids(input, NetworthCategories.MUSEUM)).containsExactly("FARM_SUIT_HELMET", "ENCHANTED_GOLD");
        assertThat(input.states()).containsEntry(NetworthCategories.MUSEUM, NetworthApi.STATE_OK);
    }

    @Test
    void cakeBagYearsAndToolkitsAndOther() {
        MemberInput input = player();
        NwItem bag = input.input().items().get(NetworthCategories.ENDER_CHEST).getFirst();
        assertThat(bag.extra().get("new_year_cake_bag_years")).isEqualTo(List.of(1L, 2L, 300L));
        // candy inventory, and the farming toolkit's tools not in use
        assertThat(ids(input, NetworthApi.CATEGORY_OTHER)).containsExactly("GREEN_CANDY",
                "THEORETICAL_HOE_CARROT_1");
    }

    @Test
    void sectionsTheApiHidesAreApiOffNotZero() {
        Map<String, Object> profile = profile();
        MemberInput member = ApiProfileMapper.member(MEMBER, ApiProfileMapper.members(profile).get(MEMBER), profile,
                ApiProfileMapper.museumMember(museumBody, MEMBER), true);
        assertThat(member.states()).containsEntry(NetworthCategories.INVENTORY, NetworthApi.STATE_API_OFF)
                .containsEntry(NetworthCategories.ACCESSORIES, NetworthApi.STATE_API_OFF)
                .containsEntry(NetworthCategories.SACKS, NetworthApi.STATE_API_OFF)
                .containsEntry(NetworthCategories.ESSENCE, NetworthApi.STATE_API_OFF)
                .containsEntry(NetworthCategories.MUSEUM, NetworthApi.STATE_API_OFF)
                .containsEntry(NetworthCategories.PURSE, NetworthApi.STATE_OK)
                .containsEntry(NetworthCategories.PETS, NetworthApi.STATE_OK)
                // banking is on for the profile: no personal bank yet is 0, not hidden
                .containsEntry(NetworthCategories.BANK_PERSONAL, NetworthApi.STATE_OK);
        assertThat(member.input().coins()).containsEntry(NetworthCategories.BANK_PERSONAL, 0.0);
        assertThat(member.input().items()).isEmpty();

        MemberInput notFetched = ApiProfileMapper.member(MEMBER, ApiProfileMapper.members(profile).get(MEMBER),
                profile, null, false);
        assertThat(notFetched.states()).containsEntry(NetworthCategories.MUSEUM, NetworthApi.STATE_NOT_FETCHED);

        Map<String, Object> kiwi = ApiProfileMapper.profile(body,
                UUID.fromString("7a7a7a7a-7a7a-4a7a-8a7a-7a7a7a7a7a7a")).orElseThrow();
        MemberInput noBanking = ApiProfileMapper.member(PLAYER, ApiProfileMapper.members(kiwi).get(PLAYER), kiwi,
                null, false);
        assertThat(noBanking.states()).containsEntry(NetworthCategories.BANK_COOP, NetworthApi.STATE_API_OFF)
                .containsEntry(NetworthCategories.BANK_PERSONAL, NetworthApi.STATE_API_OFF)
                .containsEntry(NetworthCategories.PETS, NetworthApi.STATE_API_OFF);
    }

    @Test
    void brokenBlobsAreSkipped() {
        assertThat(Nbt.items(NbtFixtures.items(List.of()))).isEmpty();
        Map<String, Object> member = Map.of("inventory", Map.of("inv_contents", Map.of("data", "not-nbt!")));
        MemberInput input = ApiProfileMapper.member(PLAYER, member, Map.of(), null, false);
        assertThat(input.input().items()).isEmpty();
        assertThat(input.states()).containsEntry(NetworthCategories.INVENTORY, NetworthApi.STATE_OK);
    }
}
