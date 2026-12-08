package de.vantrex.skysens.backend.networth.domain.api;

import de.vantrex.skysens.shared.bi.api.NetworthApi;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.networth.model.NetworthInput;
import de.vantrex.skysens.shared.networth.model.NwItem;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Hypixel's profile API answer to the valuation engine's input, as SkyHelper-Networth's {@code helper/parseItems.js}
 * and {@code ProfileNetworthCalculator} (commit {@code 2d01661}) read it, mapped onto SkySens' networth categories.
 * Pure Java: the answer comes in as the plain tree Jackson reads ({@code Map}, {@code List}, scalars).
 *
 * <p>Sections of a member ({@code profile.members.<uuid>}):
 * <table>
 *     <tr><th>Path</th><th>Category</th></tr>
 *     <tr><td>{@code inventory.inv_contents}</td><td>INVENTORY</td></tr>
 *     <tr><td>{@code inventory.inv_armor}</td><td>ARMOR</td></tr>
 *     <tr><td>{@code inventory.equipment_contents}, {@code loadout.equipment.*}</td><td>EQUIPMENT</td></tr>
 *     <tr><td>{@code loadout.armor.*} (else {@code inventory.wardrobe_contents})</td><td>WARDROBE</td></tr>
 *     <tr><td>{@code inventory.ender_chest_contents}</td><td>ENDER_CHEST</td></tr>
 *     <tr><td>{@code inventory.backpack_contents.*}, {@code inventory.backpack_icons.*}</td><td>BACKPACKS</td></tr>
 *     <tr><td>{@code inventory.bag_contents.talisman_bag}</td><td>ACCESSORIES</td></tr>
 *     <tr><td>{@code inventory.bag_contents.quiver / fishing_bag / potion_bag}</td><td>QUIVER, FISHING_BAG,
 *     POTION_BAG</td></tr>
 *     <tr><td>{@code inventory.personal_vault_contents}</td><td>PERSONAL_VAULT</td></tr>
 *     <tr><td>{@code inventory.sacks_counts} (or {@code sacks_counts}), {@code inventory.bag_contents.sacks_bag}</td>
 *     <td>SACKS</td></tr>
 *     <tr><td>{@code pets_data.pets}</td><td>PETS</td></tr>
 *     <tr><td>{@code currencies.essence}</td><td>ESSENCE</td></tr>
 *     <tr><td>{@code currencies.coin_purse}, {@code profile.bank_account}</td><td>PURSE, BANK_PERSONAL</td></tr>
 *     <tr><td>profile's {@code banking.balance}</td><td>BANK_COOP</td></tr>
 *     <tr><td>museum answer {@code members.<uuid>.items / special}</td><td>MUSEUM</td></tr>
 *     <tr><td>{@code shared_inventory.candy_inventory_contents / carnival_mask_inventory_contents},
 *     {@code garden_player_data.farming_toolkit}, {@code foraging.hunting_toolkit}</td><td>OTHER (not tracked)</td></tr>
 * </table>
 *
 * <p>A section the member's API settings hide is missing from the answer: its categories are
 * {@link NetworthApi#STATE_API_OFF}, never 0. An item blob that can't be decoded is skipped (as SkyHelper does).
 */
public final class ApiProfileMapper {

    private static final List<String> INVENTORY_CATEGORIES = List.of(NetworthCategories.INVENTORY,
            NetworthCategories.ARMOR, NetworthCategories.EQUIPMENT, NetworthCategories.WARDROBE,
            NetworthCategories.ENDER_CHEST, NetworthCategories.BACKPACKS, NetworthCategories.ACCESSORIES,
            NetworthCategories.QUIVER, NetworthCategories.FISHING_BAG, NetworthCategories.POTION_BAG,
            NetworthCategories.PERSONAL_VAULT, NetworthCategories.SACKS);

    /** Identity prefix of pets ({@code pet:<index in pets_data.pets>}). */
    public static final String PET_IDENTITY = "pet:";

    private ApiProfileMapper() {
    }

    /**
     * One member's input.
     *
     * @param member        the member's entry in the profile
     * @param profile       the profile (for {@code banking})
     * @param museum        the member's entry in the museum answer, or {@code null}
     * @param museumFetched whether the museum was fetched at all (else MUSEUM is {@link NetworthApi#STATE_NOT_FETCHED})
     */
    public static MemberInput member(UUID uuid, Map<String, Object> member, Map<String, Object> profile,
            Map<String, Object> museum, boolean museumFetched) {
        Map<String, List<NwItem>> items = new LinkedHashMap<>();
        Map<String, Double> coins = new LinkedHashMap<>();
        Map<String, String> states = new LinkedHashMap<>();

        Map<String, Object> inventory = map(member.get("inventory"));
        if (inventory == null) {
            INVENTORY_CATEGORIES.forEach(c -> states.put(c, NetworthApi.STATE_API_OFF));
        } else {
            INVENTORY_CATEGORIES.forEach(c -> states.put(c, NetworthApi.STATE_OK));
            add(items, NetworthCategories.ARMOR, blob(inventory.get("inv_armor")));
            add(items, NetworthCategories.EQUIPMENT, blob(inventory.get("equipment_contents")));
            add(items, NetworthCategories.INVENTORY, blob(inventory.get("inv_contents")));
            add(items, NetworthCategories.ENDER_CHEST, blob(inventory.get("ender_chest_contents")));
            Map<String, Object> bags = map(inventory.get("bag_contents"));
            if (bags != null) {
                add(items, NetworthCategories.ACCESSORIES, blob(bags.get("talisman_bag")));
                add(items, NetworthCategories.FISHING_BAG, blob(bags.get("fishing_bag")));
                add(items, NetworthCategories.POTION_BAG, blob(bags.get("potion_bag")));
                add(items, NetworthCategories.SACKS, blob(bags.get("sacks_bag")));
                add(items, NetworthCategories.QUIVER, blob(bags.get("quiver")));
            }
            add(items, NetworthCategories.PERSONAL_VAULT, blob(inventory.get("personal_vault_contents")));
            for (String key : List.of("backpack_contents", "backpack_icons")) {
                Map<String, Object> pages = map(inventory.get(key));
                if (pages != null) {
                    pages.values().forEach(page -> add(items, NetworthCategories.BACKPACKS, blob(page)));
                }
            }
            Map<String, Object> loadout = map(member.get("loadout"));
            if (loadout != null) {
                slots(items, NetworthCategories.WARDROBE, map(loadout.get("armor")),
                        List.of("HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS"));
                slots(items, NetworthCategories.EQUIPMENT, map(loadout.get("equipment")),
                        List.of("EQUIPMENT_SLOT_1", "EQUIPMENT_SLOT_2", "EQUIPMENT_SLOT_3", "EQUIPMENT_SLOT_4"));
            } else {
                add(items, NetworthCategories.WARDROBE, blob(inventory.get("wardrobe_contents")));
            }
        }

        Map<String, Object> sacks = map(member.get("sacks_counts"));
        if (sacks == null && inventory != null) {
            sacks = map(inventory.get("sacks_counts"));
        }
        if (sacks != null) {
            states.put(NetworthCategories.SACKS, NetworthApi.STATE_OK);
            sacks.forEach((id, amount) -> {
                long count = number(amount);
                if (count != 0) {
                    items.computeIfAbsent(NetworthCategories.SACKS, k -> new ArrayList<>())
                            .add(NwItem.basic(id, count, null, null));
                }
            });
        }

        Map<String, Object> currencies = map(member.get("currencies"));
        Map<String, Object> essence = currencies == null ? null : map(currencies.get("essence"));
        if (essence == null) {
            states.put(NetworthCategories.ESSENCE, NetworthApi.STATE_API_OFF);
        } else {
            states.put(NetworthCategories.ESSENCE, NetworthApi.STATE_OK);
            essence.forEach((type, data) -> {
                Map<String, Object> entry = map(data);
                long current = entry == null ? 0 : number(entry.get("current"));
                if (current != 0) {
                    items.computeIfAbsent(NetworthCategories.ESSENCE, k -> new ArrayList<>())
                            .add(NwItem.basic("ESSENCE_" + type.toUpperCase(Locale.ROOT), current, null,
                                    null));
                }
            });
        }

        Map<String, Object> pets = map(member.get("pets_data"));
        List<?> petList = pets == null ? null : pets.get("pets") instanceof List<?> l ? l : null;
        states.put(NetworthCategories.PETS, petList == null ? NetworthApi.STATE_API_OFF : NetworthApi.STATE_OK);
        if (petList != null) {
            int index = 0;
            for (Object pet : petList) {
                Map<String, Object> info = map(pet);
                if (info != null) {
                    // the identity matches a pet's values across the four engine runs (ApiValuation)
                    items.computeIfAbsent(NetworthCategories.PETS, k -> new ArrayList<>())
                            .add(new NwItem("PET", 1, null, List.of(), Map.of("petInfo", new LinkedHashMap<>(info)),
                                    PET_IDENTITY + index));
                }
                index++;
            }
        }

        if (!museumFetched) {
            states.put(NetworthCategories.MUSEUM, NetworthApi.STATE_NOT_FETCHED);
        } else if (museum == null) {
            states.put(NetworthCategories.MUSEUM, NetworthApi.STATE_API_OFF);
        } else {
            states.put(NetworthCategories.MUSEUM, NetworthApi.STATE_OK);
            museum(items, museum);
        }

        Map<String, Object> shared = map(member.get("shared_inventory"));
        if (shared != null) {
            add(items, NetworthApi.CATEGORY_OTHER, blob(shared.get("candy_inventory_contents")));
            add(items, NetworthApi.CATEGORY_OTHER, blob(shared.get("carnival_mask_inventory_contents")));
        }
        Map<String, Object> garden = map(member.get("garden_player_data"));
        if (garden != null) {
            toolkit(items, garden.get("farming_toolkit"));
        }
        Map<String, Object> foraging = map(member.get("foraging"));
        if (foraging != null) {
            toolkit(items, foraging.get("hunting_toolkit"));
        }
        if (items.containsKey(NetworthApi.CATEGORY_OTHER)) {
            states.put(NetworthApi.CATEGORY_OTHER, NetworthApi.STATE_OK);
        }

        // Coins: purse and the personal bank of the member, the profile's bank once per profile.
        Object purse = currencies == null ? null : currencies.get("coin_purse");
        putCoins(coins, states, NetworthCategories.PURSE, purse);
        Map<String, Object> memberProfile = map(member.get("profile"));
        Map<String, Object> banking = map(profile.get("banking"));
        Object personal = memberProfile == null ? null : memberProfile.get("bank_account");
        if (personal == null && banking != null) {
            personal = 0; // banking API on, no personal bank yet
        }
        putCoins(coins, states, NetworthCategories.BANK_PERSONAL, personal);
        putCoins(coins, states, NetworthCategories.BANK_COOP, banking == null ? null : banking.get("balance"));

        cakeBags(items);
        return new MemberInput(uuid, new NetworthInput(items, coins), states);
    }

    /**
     * What the engine values for one member and which categories the API showed.
     *
     * @param states per category {@link NetworthApi#STATE_OK}, {@link NetworthApi#STATE_API_OFF} or
     *               {@link NetworthApi#STATE_NOT_FETCHED}
     */
    public record MemberInput(UUID member, NetworthInput input, Map<String, String> states) {
    }

    /** The profile with that id in a profiles answer. */
    public static Optional<Map<String, Object>> profile(Map<String, Object> body, UUID profileId) {
        if (!(body.get("profiles") instanceof List<?> profiles)) {
            return Optional.empty();
        }
        for (Object entry : profiles) {
            Map<String, Object> profile = map(entry);
            if (profile != null && profileId.equals(uuid(profile.get("profile_id")))) {
                return Optional.of(profile);
            }
        }
        return Optional.empty();
    }

    /** Current members of a profile (members with a deletion notice are left out), in the answer's order. */
    public static Map<UUID, Map<String, Object>> members(Map<String, Object> profile) {
        Map<UUID, Map<String, Object>> out = new LinkedHashMap<>();
        Map<String, Object> members = map(profile.get("members"));
        if (members == null) {
            return out;
        }
        members.forEach((key, value) -> {
            UUID uuid = uuid(key);
            Map<String, Object> member = map(value);
            if (uuid == null || member == null) {
                return;
            }
            Map<String, Object> memberProfile = map(member.get("profile"));
            if (memberProfile != null && memberProfile.get("deletion_notice") != null) {
                return;
            }
            out.put(uuid, member);
        });
        return out;
    }

    /** A member's entry in a museum answer ({@code members.<uuid>}), or {@code null}. */
    public static Map<String, Object> museumMember(Map<String, Object> museumBody, UUID member) {
        Map<String, Object> members = map(museumBody.get("members"));
        if (members == null) {
            return null;
        }
        for (Map.Entry<String, Object> entry : members.entrySet()) {
            if (member.equals(uuid(entry.getKey()))) {
                return map(entry.getValue());
            }
        }
        return null;
    }

    /** A UUID with or without dashes, or {@code null}. */
    public static UUID uuid(Object value) {
        if (!(value instanceof String text)) {
            return null;
        }
        try {
            if (text.length() == 36) {
                return UUID.fromString(text);
            }
            if (text.length() == 32) {
                return new UUID(Long.parseUnsignedLong(text.substring(0, 16), 16),
                        Long.parseUnsignedLong(text.substring(16), 16));
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        return null;
    }

    // ------------------------------------------------------------------ sections

    private static void slots(Map<String, List<NwItem>> items, String category, Map<String, Object> layouts,
            List<String> slots) {
        if (layouts == null) {
            return;
        }
        for (Object layout : layouts.values()) {
            Map<String, Object> pieces = map(layout);
            if (pieces != null) {
                for (String slot : slots) {
                    add(items, category, blob(pieces.get(slot)));
                }
            }
        }
    }

    private static void museum(Map<String, List<NwItem>> items, Map<String, Object> museum) {
        Map<String, Object> donated = map(museum.get("items"));
        if (donated != null) {
            for (Object value : donated.values()) {
                Map<String, Object> entry = map(value);
                if (entry != null && !Boolean.TRUE.equals(entry.get("borrowing"))) {
                    add(items, NetworthCategories.MUSEUM, blob(entry.get("items")));
                }
            }
        }
        if (museum.get("special") instanceof List<?> special) {
            for (Object value : special) {
                Map<String, Object> entry = map(value);
                if (entry != null) {
                    add(items, NetworthCategories.MUSEUM, blob(entry.get("items")));
                }
            }
        }
    }

    /** SkyHelper's {@code parseToolkit}: unlocked toolkits, the tools not in use; each blob is one item's attributes. */
    private static void toolkit(Map<String, List<NwItem>> items, Object value) {
        Map<String, Object> toolkit = map(value);
        if (toolkit == null || !truthy(toolkit.get("IS_UNLOCKED"))) {
            return;
        }
        Map<String, Object> inUse = map(toolkit.get("IN_USE"));
        for (Map.Entry<String, Object> category : toolkit.entrySet()) {
            if (category.getKey().equals("IN_USE") || category.getKey().equals("IS_UNLOCKED")) {
                continue;
            }
            Map<String, Object> tools = map(category.getValue());
            if (tools == null) {
                continue;
            }
            Map<String, Object> used = inUse == null ? null : map(inUse.get(category.getKey()));
            for (Map.Entry<String, Object> tool : tools.entrySet()) {
                if (used != null && Boolean.TRUE.equals(used.get(tool.getKey()))) {
                    continue;
                }
                Map<String, Object> blob = map(tool.getValue());
                if (blob == null || !(blob.get("data") instanceof String data) || data.isEmpty()) {
                    continue;
                }
                try {
                    Map<String, Object> extra = Nbt.decode(data);
                    if (extra.get("id") instanceof String id && !id.isEmpty()) {
                        items.computeIfAbsent(NetworthApi.CATEGORY_OTHER, k -> new ArrayList<>())
                                .add(new NwItem(id, 1, null, List.of(), extra, null));
                    }
                } catch (IllegalArgumentException e) {
                    // skipped like SkyHelper's decode failure
                }
            }
        }
    }

    /** {@code new_year_cake_bag_data} (gzipped NBT bytes) into {@code new_year_cake_bag_years}, as SkyHelper does. */
    private static void cakeBags(Map<String, List<NwItem>> items) {
        for (List<NwItem> list : items.values()) {
            for (NwItem item : list) {
                if (!(item.extra().get("new_year_cake_bag_data") instanceof List<?> data)) {
                    continue;
                }
                ByteArrayOutputStream bytes = new ByteArrayOutputStream(data.size());
                for (Object b : data) {
                    bytes.write(b instanceof Number n ? n.intValue() : 0);
                }
                List<Object> years = new ArrayList<>();
                try {
                    for (Map<String, Object> cake : Nbt.items(bytes.toByteArray())) {
                        Map<String, Object> extra = extra(cake);
                        if (cake.get("id") != null && extra != null && truthy(extra.get("new_years_cake"))) {
                            years.add(extra.get("new_years_cake"));
                        }
                    }
                } catch (IllegalArgumentException e) {
                    continue;
                }
                item.extra().put("new_year_cake_bag_years", years);
            }
        }
    }

    // ------------------------------------------------------------------ items

    /** The items of an inventory blob ({@code {type, data}}); empty when absent or not decodable. */
    private static List<NwItem> blob(Object value) {
        Map<String, Object> blob = map(value);
        if (blob == null || !(blob.get("data") instanceof String data) || data.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> decoded;
        try {
            decoded = Nbt.items(data);
        } catch (IllegalArgumentException e) {
            return List.of();
        }
        List<NwItem> out = new ArrayList<>();
        for (Map<String, Object> entry : decoded) {
            NwItem item = item(entry);
            if (item != null) {
                out.add(item);
            }
        }
        return out;
    }

    /** One decoded slot; {@code null} for an empty slot or an item without SkyBlock attributes. */
    private static NwItem item(Map<String, Object> entry) {
        Map<String, Object> extra = extra(entry);
        if (extra == null || extra.isEmpty()) {
            return null;
        }
        String id = extra.get("id") instanceof String s ? s : null;
        if ((id == null || id.isEmpty()) && extra.get("petInfo") == null) {
            return null;
        }
        Map<String, Object> tag = map(entry.get("tag"));
        Map<String, Object> display = tag == null ? null : map(tag.get("display"));
        String name = display != null && display.get("Name") instanceof String n ? n : null;
        List<String> lore = new ArrayList<>();
        if (display != null && display.get("Lore") instanceof List<?> lines) {
            for (Object line : lines) {
                if (line instanceof String text) {
                    lore.add(text);
                }
            }
        }
        long count = entry.get("Count") instanceof Number n ? n.longValue() : 1;
        return new NwItem(id, Math.max(1, count), name, lore, extra, null);
    }

    private static Map<String, Object> extra(Map<String, Object> entry) {
        Map<String, Object> tag = map(entry.get("tag"));
        return tag == null ? null : map(tag.get("ExtraAttributes"));
    }

    private static void add(Map<String, List<NwItem>> items, String category, List<NwItem> found) {
        if (!found.isEmpty()) {
            items.computeIfAbsent(category, k -> new ArrayList<>()).addAll(found);
        }
    }

    private static void putCoins(Map<String, Double> coins, Map<String, String> states, String category,
            Object value) {
        if (value instanceof Number n && Double.isFinite(n.doubleValue())) {
            coins.put(category, Math.max(0, n.doubleValue()));
            states.put(category, NetworthApi.STATE_OK);
        } else {
            states.put(category, NetworthApi.STATE_API_OFF);
        }
    }

    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }

    private static boolean truthy(Object value) {
        if (value == null || Boolean.FALSE.equals(value)) {
            return false;
        }
        if (value instanceof Number n) {
            return n.doubleValue() != 0;
        }
        return !(value instanceof String s) || !s.isEmpty();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }
}
